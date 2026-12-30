# 06: Search follows the apps block

The search list *is* the user's apps, so it takes its layout from the favorites block instead
of having its own knobs:

- **Column.** Result rows, the category label and the input align left, centre or right to
  match the favorites anchor column in the current orientation.
- **Size and style.** Result rows render with the favorites `appSize` and button style, the same
  variant and padding as home.
- **No favorites block** (module deleted, or no instance on home): use centre and plain text at
  today's size. These are today's values.

**How it is exposed.** The core defines a tiny contract,
`interface SearchLook { val column: Int; val size: Float; val style: Int }`. The search layer
reads it through `host`. The favorites module registers one by calling `host.searchLook(...)`.
Add this method to `Host` with a default of none.

The bottom-anchored ordering (best match nearest the input), the fades, the universal
category jump, and the gestures are all unchanged.

Moving the apps in the editor therefore moves search too. Nothing else changes in search.
