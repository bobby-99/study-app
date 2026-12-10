# INTERACTIVE_SPEC: NOT IMPLEMENTED

Status: proposal only. No `interactive`, `simulation`, expression evaluator or action dispatcher exists in the app yet. Do not teach a chatbot any of this until it ships.

Planned for phase 4 (see suggestions.md section 4). Before building, these must be decided and written here:
1. Final field names for `interactive` (`id`, `state`, `layout`, components, `bind`, `action`).
2. Expression language: literals, `{"var": "n"}`, arithmetic, comparisons, boolean logic, conditionals, string format. Operator arity, numeric coercion, missing values, division by zero, array indexing, error behaviour. Not claimed to be JSON Logic compatible.
3. Actions: set, increment, decrement, toggle, reset first.
4. Bounds: state size, evaluation steps, node count, nesting, drawing size.
5. State scope: document id + block id (the stable block ids from CONTENT_SPEC already exist for this).

Proposed first demo, as in suggestions.md: slider bound to `n`, two metrics (`n` and `n*n`), reset button.

Plan: build the expression evaluator and action reducer as plain Kotlin in `core/` first, so they are unit-tested here without a phone, then add the Compose renderer.
