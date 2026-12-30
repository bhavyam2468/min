# Writing a min search plugin (a separate app)

A plugin adds its own section of search results to min without changing min's code. It is an ordinary Android app
with one content provider.

## Manifest

```xml
<provider
    android:name=".MinSearch"
    android:authorities="com.example.files.minsearch"
    android:label="Files"
    android:exported="true">
    <intent-filter>
        <action android:name="dev.bhavyam.min.plugin.SEARCH" />
    </intent-filter>
</provider>
```

`android:label` is the name of its section.

## The query

min calls `query()` on `content://<authority>/search?q=<text>&limit=30` from a background thread.
It cancels the call through the `CancellationSignal` when the user keeps typing. Return a cursor
with these columns, best result first:

| column | meaning |
|---|---|
| `title` | the line shown in the list (required) |
| `intent` | what tapping it starts: `Intent.toUri(Intent.URI_INTENT_SCHEME)` (required) |

```kotlin
override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
    val q = uri.getQueryParameter("q").orEmpty()
    val c = MatrixCursor(arrayOf("title", "intent"))
    for (file in findFiles(q).take(30)) {
        val open = Intent(context, OpenActivity::class.java).putExtra("path", file.path)
        c.addRow(arrayOf(file.name, open.toUri(Intent.URI_INTENT_SCHEME)))
    }
    return c
}
```

## Rules min enforces

- **Plugins are off by default.** The user turns each one on in Settings → Plugins.
- **min ranks results with its own matcher.** A plugin can't force its results to the top.
- **Intents are reduced to a plain new-task activity launch.** URI permission grants, selectors and
  clip data are stripped, and nothing may target min itself. To open your own content (files, for
  example), point the intent at your own activity and open the content from there.
- **Answer quickly.** A slow or crashing plugin only affects its own results.
- **min finds plugins when it starts.** After installing a plugin, restart min.
