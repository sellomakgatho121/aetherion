// Clause-level streaming for Live mode: turns streamed Markdown into short speakable clauses as soon as each one is
// complete, so the voice can start before the reply has finished. Pure functions; live.ts owns the timers and bridge
// calls, voice.ts the `speakable` cleanup.
import { speakable } from './voice'

/** How long Live mode waits after sending a prompt before it says a filler ("One moment."). */
export const FILLER_DELAY_MS = 450
/** A clause cut at a comma, semicolon or colon must be at least this long, so short asides stay whole. */
const MIN_BREAK = 40
/** A clause with no sentence end by now is cut at the last space, so the first word is never held back for long. */
const MAX_CLAUSE = 180

const GENERIC_TOOLS = new Set(['', 'tool', 'tool_call', 'mcp__tool_call', 'canvas'])

const FILLERS: Record<'generic' | 'web' | 'check' | 'calendar' | 'mail', string[]> = {
  generic: ['One moment.', 'Just a second.'],
  web: ['Let me look that up.', 'Looking that up.'],
  check: ['Let me check.', 'Let me take a look.'],
  calendar: ['Checking your calendar.', 'Let me check your calendar.'],
  mail: ['Checking your mail.', 'Let me check your mail.']
}

/** The short line Live mode says while Hermes works, chosen from the first tool it calls. It never claims more than
 *  the tool name says; `turn` rotates between the variants of the same kind. */
export function fillerForTool(name: string | null | undefined, turn = 0): string {
  const n = (name || '').toLowerCase()
  const kind = GENERIC_TOOLS.has(n)
    ? 'generic'
    : n === 'web_search' || n === 'web_extract' || n.startsWith('browser_')
      ? 'web'
      : n === 'read_file' || n === 'search_files'
        ? 'check'
        : n.includes('calendar')
          ? 'calendar'
          : /mail|inbox|email/.test(n)
            ? 'mail'
            : 'generic'
  const lines = FILLERS[kind]
  return lines[Math.abs(turn) % lines.length]
}

/** The tool worth naming for the filler: a later, specific name replaces a generic one ("tool_call", "canvas"). */
export function toolForFiller(current: string | null, next: string): string | null {
  const n = (next || '').toLowerCase()
  if (!n || GENERIC_TOOLS.has(n)) return current
  if (current && !GENERIC_TOOLS.has(current.toLowerCase())) return current
  return next
}

export interface ClauseStream {
  /** The raw reply text received so far. */
  raw(): string
  /** Add streamed reply text; returns the clauses that are complete now (already speakable). */
  push(delta: string): string[]
  /** A tool call ended the current assistant message: flush the clause in progress and start a new message. */
  boundary(): string[]
  /** The reply ended with `finalText`: flushes what is left, including any tail the streamed text missed. */
  finish(finalText?: string): string[]
}

interface Fence {
  ch: string
  len: number
}

/** A fence opener on a line ("```py", "~~~"), or null. An inline code span ("```x```") is not a fence. */
function fenceOpenAt(line: string): Fence | null {
  const m = /^ {0,3}(`{3,}|~{3,})(.*)$/.exec(line)
  if (!m) return null
  if (m[1][0] === '`' && m[2].includes('`')) return null
  return { ch: m[1][0], len: m[1].length }
}

/** An unfinished line that could still become a fence opener (only spaces, or only backticks / tildes after them). */
function couldBeFence(rest: string): boolean {
  return /^ {0,3}$/.test(rest) || /^ {0,3}(?:`+|~+)$/.test(rest)
}

/** A sentence end at `i`: `.` `!` `?` `…` followed by whitespace, never a decimal, a URL's dot or a list number. */
function sentenceEnd(raw: string, i: number, final: boolean): boolean {
  const c = raw[i]
  if (c !== '.' && c !== '!' && c !== '?' && c !== '…') return false
  const next = i + 1 < raw.length ? raw[i + 1] : ''
  if (!next) return final // could still become "3.5" or a URL: wait for more text
  if (!/\s/.test(next)) return false
  if (c === '.') {
    // "1. item": digits from the start of the line are a list number, not a sentence
    let k = i - 1
    while (k >= 0 && /\d/.test(raw[k])) k--
    if (k < i - 1 && (k < 0 || raw[k] === '\n' || raw.slice(0, k + 1).trim() === '')) return false
  }
  return true
}

/** Streams clauses out of Markdown text as it arrives. Fenced code blocks are skipped whole (an unclosed fence at
 *  the end is dropped); clauses end at a sentence end, a line break, a comma / semicolon / colon in a clause of at
 *  least `MIN_BREAK` characters, or a space once the clause reaches `MAX_CLAUSE`. `boundary()` ends the current
 *  assistant message at a tool call so `finish(finalText)` compares the final text with the message it belongs to. */
export function createClauseStream(): ClauseStream {
  let raw = ''
  let pos = 0 // start of the first text not yet said or skipped
  let segStart = 0 // start of the current assistant message's streamed text in raw
  let fence: Fence | null = null // inside a fenced block that has not closed yet

  const emit = (from: number, to: number, out: string[]) => {
    const text = speakable(raw.slice(from, to)).trim()
    if (text) out.push(text)
  }

  // Index just past the closing fence line of `f` at or after `from`, or -1 while no closing line is complete yet.
  const closingFence = (from: number, f: Fence, final: boolean): number => {
    let i = from
    while (i < raw.length) {
      const nl = raw.indexOf('\n', i)
      const line = raw.slice(i, nl < 0 ? raw.length : nl)
      const m = /^ {0,3}(`{3,}|~{3,})[ \t]*$/.exec(line)
      if (m && m[1][0] === f.ch && m[1].length >= f.len) {
        if (nl < 0 && !final) return -1 // the closing line may still get more characters
        return nl < 0 ? raw.length : nl + 1
      }
      if (nl < 0) return -1
      i = nl + 1
    }
    return -1
  }

  const drain = (final: boolean, out: string[]) => {
    let start = pos
    let i = pos
    while (i < raw.length) {
      if (fence) {
        const after = closingFence(i, fence, final)
        if (after < 0) {
          if (final) pos = raw.length // never closed: say nothing of it
          return
        }
        fence = null
        i = pos = start = after
        continue
      }
      const lineStart = i === 0 || raw[i - 1] === '\n'
      if (lineStart && raw[i] !== '\n') {
        const nl = raw.indexOf('\n', i)
        if (nl < 0) {
          if (final) {
            const open = fenceOpenAt(raw.slice(i))
            if (open) {
              if (i > start) emit(start, i, out) // the words before the block
              pos = raw.length
              return
            }
          } else if (couldBeFence(raw.slice(i))) {
            break // hold only the unfinished line: it could still open a fence
          }
        } else {
          const open = fenceOpenAt(raw.slice(i, nl))
          if (open) {
            if (i > start) emit(start, i, out) // the words before the block
            const afterOpen = nl + 1
            const after = closingFence(afterOpen, open, final)
            if (after < 0) {
              if (final) {
                pos = raw.length
                return
              }
              fence = open
              i = pos = start = afterOpen
              return
            }
            i = pos = start = after
            continue
          }
        }
      }
      const c = raw[i]
      const next = i + 1 < raw.length ? raw[i + 1] : ''
      if (c === '\n') {
        if (raw.slice(start, i).trim() !== '') emit(start, i + 1, out)
        i = pos = start = i + 1
        continue
      }
      const punct = c === ',' || c === ';' || c === ':'
      if (sentenceEnd(raw, i, final) || (punct && /\s/.test(next) && i + 1 - start >= MIN_BREAK)) {
        emit(start, i + 1, out)
        i = pos = start = i + 1
        continue
      }
      if (i + 1 - start >= MAX_CLAUSE && /\s/.test(c)) {
        emit(start, i, out)
        i = pos = start = i + 1
        continue
      }
      i++
    }
    if (final) {
      if (start < raw.length) emit(start, raw.length, out)
      pos = raw.length
    }
  }

  return {
    raw: () => raw,
    push(delta: string): string[] {
      const out: string[] = []
      if (!delta) return out
      raw += delta
      drain(false, out)
      return out
    },
    boundary(): string[] {
      const out: string[] = []
      raw += '\n'
      drain(false, out)
      segStart = raw.length
      return out
    },
    finish(finalText?: string): string[] {
      const out: string[] = []
      if (finalText != null) {
        const ft = finalText.trim()
        if (ft) {
          const segment = raw.slice(segStart)
          if (!segment.trim()) {
            // Nothing streamed for this message: speak the finished text unless it was already said earlier in the turn.
            if (!raw.includes(ft)) {
              if (raw && !/\s$/.test(raw)) raw += '\n'
              raw += finalText
            }
          } else if (finalText.startsWith(segment)) {
            raw += finalText.slice(segment.length)
          }
          // else: the streamed words stand (replaced text, or a prefix the stream missed: its tail was already said).
        }
      }
      drain(true, out)
      return out
    }
  }
}
