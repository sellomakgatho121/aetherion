# Blood tools (`tools/blood/`)

Developer tools in this repository written in [Blood](https://github.com/anomalyco/blood), pinned to 0.0.28 in
`workspace.blood`. Blood is the language for new standalone tools and CLIs here; the existing Python and shell tools
stay as they are until ported one at a time.

## Layout

- `workspace.blood`: the Blood workspace (`members: ["changelog"]`, `toolchain: "0.0.28"`).
- `changelog/`: the full port of `tools/changelog.py` (`check`, `show`, `release`, `page`, same output and exit
  codes). `changelog.blood` is the program, `changelog_tests.blood` its tests.

## Commands (run from `tools/blood`)

    blood check
    blood lint
    blood test
    blood build changelog -o build/changelog

Always pass `-o` when building the changelog binary: without it, Blood names the output `changelog` in the workspace
root, which is the package folder (on Windows it adds `.exe`, which is why it happens to work there).
`tools/blood/build/` is ignored by `.gitignore`. Native builds and tests need Clang 16+ and a linker: on Windows,
LLVM (`clang`, `lld-link`), MSVC C++ Build Tools and the Windows SDK; on Linux, Clang. `blood test --engine vm` cannot run
`changelog_tests.blood`: the tests use host-backed layers (`SystemFs`, `Env.Test`, `Stdio.Capture`), which the VM
engine refuses. Use the default native engine.

## Parity with `tools/changelog.py`

`tools/test_changelog_parity.py` builds the binary (`blood build changelog -o ...`) and runs it beside the Python
module on the same fixture repositories, comparing exit status, stdout, stderr and the files left behind. Intentional
differences, not compared as text: usage is one line on stderr (Python prints its docstring to stdout), both exit 2;
I/O errors print `changelog: I/O error` (Python shows a traceback), both exit 1; `--root DIR` with a current-directory
default root replaces the Python module's script-relative root. `tools/check.sh blood` and CI's `blood` job run the
Blood checks and the parity tests.
