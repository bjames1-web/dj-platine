# CLAUDE.md

## Starting

- Tell me in a sentence or two what you plan to do. After that, update me only when you begin a major new part, change the plan or launch something slow.
- If my request doesn't say what I'll judge the result on, and it would change the work, ask everything in one message.
- When I send a marked-up screenshot, change what's marked. Whatever isn't marked stays as it was.
- When I say "make it better" or "no good", look at the actual screen, tell me the worst problems you see, and fix them all in one pass.
- Do independent thinking. Don't just blindly trust other agents. If a reviewer is wrong, say why and move on.

## How much to check

This section wins over anything else in this file about tests.

- There's no test suite here, so the check is a build. Build once, after your last change: `./gradlew :app:assembleDebug`.
- For a wording, color, spacing or single value change, that one build is the whole check.
- If the build can't run where you are, say so and don't call the change working.
- Don't add tests unless I ask.
- Don't benchmark, compare old and new, or re-run passing checks unless I ask.
- Do what I asked. If you notice other work worth doing, list it at the end and leave it alone.
- For a bug that's hard to reproduce, or a risky change like signing or the release workflow, check as much as you need to.

## Work people will see

- For a new or redesigned screen, get it working end to end first. Then look at a screenshot, or say plainly that you couldn't render it, and fix whatever looks worst.
- Treat that as the first draft. Have the `fresh-eyes` agent review it, fix what it finds, and take one more full pass. Two rounds at most.
- Skip `fresh-eyes` for small edits and for changes nobody sees.
- At the end, tell me what's still weak or what you couldn't check.
