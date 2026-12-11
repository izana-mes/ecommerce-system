---
name: token-efficient-coding
description: Reduce context and token usage during coding, debugging, code review, and repository exploration. Use for implementation and investigation tasks.
---

# Token-Efficient Coding

## Context
- Inspect repository structure before reading source files.
- Search for relevant symbols and call paths first.
- Read only files and line ranges related to the task.
- Do not scan the entire repository unless necessary.
- Reuse existing project knowledge and patterns.

## Commands and logs
- Keep command output focused.
- For large logs, use grep, tail, or bounded output.
- Never paste or read entire build logs when only errors matter.
- Report the first relevant root cause, not every repeated stack frame.

## Implementation
- Make the smallest correct change.
- Avoid unrelated refactoring and new dependencies.
- Do not recreate code that already exists.
- Follow existing architecture and conventions.
- Do not repeat unchanged context in progress reports.

## Verification
- Run the narrowest relevant test first.
- Run broader tests when the change affects shared behavior.
- Report exact commands and failures.
- Never claim tests passed unless they actually passed.

## Response
- Summarize changed files and behavior briefly.
- Mention important risks or unresolved issues only.
- Do not provide long explanations unless requested.
