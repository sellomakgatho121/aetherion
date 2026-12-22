// @vitest-environment happy-dom
import { describe, expect, test } from 'vitest'
import { createClauseStream, FILLER_DELAY_MS, fillerForTool, toolForFiller } from './livespeech'

/** Feed the text in the given pieces, as deltas arrive, and collect every clause (including the finish flush). */
function run(pieces: string[], finalText?: string): string[] {
  const s = createClauseStream()
  const out: string[] = []
  for (const p of pieces) out.push(...s.push(p))
  out.push(...s.finish(finalText))
  return out
}

describe('clause stream', () => {
  test('a sentence is said as soon as its full stop and the next character are there', () => {
    const s = createClauseStream()
    expect(s.push('Hello there. How are ')).toEqual(['Hello there.'])
    expect(s.push('you?')).toEqual([]) // "?" at the end could still be "?!" or "?x": waits for the next character
    expect(s.finish()).toEqual(['How are you?'])
  })

  test('decimals, URLs and list numbers do not end a sentence', () => {
    expect(run(['Pi is 3.14 and see example.com ', 'for more. Done.'])).toEqual(['Pi is 3.14 and see example.com for more.', 'Done.'])
    expect(run(['1. First thing\n', '2. Second thing\n'])).toEqual(['First thing', 'Second thing'])
  })

  test('a long clause breaks at a comma, and a very long one at a space', () => {
    const s = createClauseStream()
    const first = 'Sure, I can help you with that'
    expect(s.push(first + ', ')).toEqual([]) // too short for a comma break
    expect(s.push('and the rest of it is here so the clause is now long enough, ')).toEqual([
      'Sure, I can help you with that, and the rest of it is here so the clause is now long enough,'
    ])
    const long = 'word '.repeat(50)
    const clauses = run([long])
    expect(clauses.length).toBeGreaterThan(1)
    expect(clauses.every(c => c.length <= 180)).toBe(true)
    expect(clauses.join(' ')).toBe(long.trim())
  })

  test('a fenced code block is skipped whole, with the words around it kept', () => {
    const s = createClauseStream()
    const out = s.push('Here you go:\n```python\nprint("hi")\n```\nAll done.')
    expect(out).toEqual(['Here you go:'])
    expect(s.finish()).toEqual(['All done.'])
  })

  test('a fence split across deltas is still skipped, and one that never closes is dropped', () => {
    const s = createClauseStream()
    expect(s.push('Before. ')).toEqual(['Before.'])
    expect(s.push('\n``')).toEqual([])
    expect(s.push('`js\nconst x = 1\n')).toEqual([])
    expect(s.push('```\nAfter.')).toEqual([])
    expect(s.finish()).toEqual(['After.'])
    expect(run(['Before. ', '\n```\ncode that never ends'])).toEqual(['Before.'])
  })

  test('an unfinished line that is not a fence opener does not hold back the sentence before it', () => {
    const s = createClauseStream()
    expect(s.push('Hello there. How are ')).toEqual(['Hello there.'])
    expect(s.push('you doing')).toEqual([])
    expect(s.finish()).toEqual(['How are you doing'])
  })

  test('headings, list marks and table rows are cleaned like speakable()', () => {
    expect(run(['## Title\n- item one\n- item two\n| a | b |\nAfter.'])).toEqual(['Title', 'item one', 'item two', 'After.'])
  })

  test('a tool boundary flushes the clause in progress and starts a new message', () => {
    const s = createClauseStream()
    expect(s.push('Let me check that')).toEqual([])
    expect(s.boundary()).toEqual(['Let me check that'])
    expect(s.push('It is sunny. ')).toEqual(['It is sunny.'])
    expect(s.finish('It is sunny.')).toEqual([])
  })

  test('the finished reply adds only the tail the stream has not said', () => {
    const s = createClauseStream()
    expect(s.push('Hello')).toEqual([])
    expect(s.finish('Hello world.')).toEqual(['Hello world.'])
    expect(run(['Hello'], 'Well hello')).toEqual(['Hello']) // replaced text is not said again
  })

  test('the final text is spoken when nothing streamed for the message, unless it was already said earlier', () => {
    expect(run([], 'All of it.')).toEqual(['All of it.'])
    const s = createClauseStream()
    expect(s.push('Let me check that')).toEqual([])
    expect(s.boundary()).toEqual(['Let me check that'])
    expect(s.finish('It is sunny.')).toEqual(['It is sunny.'])
    const same = createClauseStream()
    expect(same.push('Let me check that')).toEqual([])
    expect(same.boundary()).toEqual(['Let me check that'])
    expect(same.finish('Let me check that')).toEqual([]) // the earlier message, already spoken
  })

  test('an empty or unfinished stream flushes what it has', () => {
    expect(run([])).toEqual([])
    expect(run(['one two three'])).toEqual(['one two three'])
  })
})

describe('filler', () => {
  test('chosen from the tool, never saying more than the tool name says', () => {
    expect(fillerForTool('web_search')).toBe('Let me look that up.')
    expect(fillerForTool('browser_navigate')).toBe('Let me look that up.')
    expect(fillerForTool('read_file')).toBe('Let me check.')
    expect(fillerForTool('search_files')).toBe('Let me check.')
    expect(fillerForTool('calendar_list_events')).toBe('Checking your calendar.')
    expect(fillerForTool('gmail_search')).toBe('Checking your mail.')
    expect(fillerForTool('terminal')).toBe('One moment.')
    expect(fillerForTool(null)).toBe('One moment.')
    expect(fillerForTool('tool_call')).toBe('One moment.')
  })

  test('the lines rotate between turns', () => {
    expect(fillerForTool('terminal', 0)).toBe('One moment.')
    expect(fillerForTool('terminal', 1)).toBe('Just a second.')
    expect(fillerForTool('terminal', 2)).toBe('One moment.')
    expect(fillerForTool('web_search', 1)).toBe('Looking that up.')
  })

  test('a specific tool name replaces a generic one, not the other way round', () => {
    expect(toolForFiller(null, 'tool_call')).toBeNull()
    expect(toolForFiller(null, 'web_search')).toBe('web_search')
    expect(toolForFiller('web_search', 'tool_call')).toBe('web_search')
    expect(toolForFiller('canvas', 'read_file')).toBe('read_file')
    expect(toolForFiller('read_file', 'terminal')).toBe('read_file')
  })

  test('the delay is short enough to hide the first token and long enough not to talk over an instant reply', () => {
    expect(FILLER_DELAY_MS).toBeGreaterThanOrEqual(300)
    expect(FILLER_DELAY_MS).toBeLessThanOrEqual(700)
  })
})
