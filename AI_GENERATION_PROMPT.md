# AI_GENERATION_PROMPT

The app copies these from Settings. They describe only what is implemented (see CONTENT_SPEC.md). The files in `app/src/main/assets/` are the source of truth:

- `prompt_simple.txt`: default. One Markdown block for a simple topic.
- `prompt_lesson.txt`: detailed lesson. Adds explanation, callout, table, math, stepper, quiz and tabs blocks.
- `prompt_interview.txt`: interview questions with Say, Know and Trap, priority and depth.
- `prompt_coding.txt`: coding problems with hint and solution.

Not included because the app cannot render them yet: revision cards, roadmaps, dynamic interactive demos. Presets ship with their screens.

When an import has errors or warnings, the import preview offers "Copy correction prompt", which lists them with JSON paths and the schema version so the chatbot can repair its own output.
