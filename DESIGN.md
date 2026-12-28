# Reviewing project resources

## Agent tools

Check `core_info(member="localization", refresh=true)` in the active project. Use `skill_call` with namespace `localization`. Request `resource` with `{"name":"workflow"}` for the workflow. Pass only text approved for the task.

| Read-only action | Inputs | Result |
| --- | --- | --- |
| `discover` | Optional `prefix` directory and `offset` | Snapshot revision, candidate paths, kinds and inline counts. Follow `next` and restart on revision changes. |
| `profile` | `locale` | Android ICU plural categories, direction, sample numbers and a fixed UTC date. |
| `review` | `source`, `candidate`, optional `term` | Empty text, format arguments, required terms, bidi controls and review flags. |
| `measure` | `text`, `locale`, `width`, `size`, `scale`, `lines` | Estimated lines, height and overflow at the specified dp width and sp size. |

Discovery is heuristic and limited to the supplied snapshot. Inspect callers before translating inline matches. Keep product labels distinct from brand names, model instructions and protocol values.

The native module uses schema 2, hostApi 1 and the host's existing pages, workspace and guide APIs. Preserve other entries in `.skill/skills.json` when binding `"localization":"0.1.0"`. Set the reference to `false` to disable it. To remove the module, review references, remove its source and rebuild. Use the project's existing Git history. Separate changes to loaders and fonts from translation updates.

## Desktop workflow

Set the paths below to the source, existing translation, previous source, reviewed entries, glossary and a new output file. Keep the plan private because it contains source text.

```sh
python3 tools/localize.py plan "$SOURCE" --target "$TARGET" --baseline "$OLD_SOURCE" --locale "$TAG"
python3 tools/localize.py generate "$SOURCE" "$TARGET" "$REVIEWED" --baseline "$OLD_SOURCE" --locale "$TAG" --glossary "$TERMS" --out "$NEW"
python3 tools/localize.py check "$SOURCE" "$NEW" --baseline "$OLD_SOURCE" --previous "$TARGET" --locale "$TAG" --glossary "$TERMS"
```

For a first JSON translation, start with `{}` as the target and omit `--baseline` and `--previous`. Omit `--glossary` if unused. Glossary checks match case-sensitive substrings.

Review changed and deleted keys separately. Copy `locale`, `sourceDigest` and `targetDigest` from the plan into the review file. Its `entries` must map exactly the planned JSON Pointer keys to approved strings. Replan if either digest changes. Generation accepts JSON string tables only and creates a new file. It preserves other translations but may change formatting.

For plain Android XML, use `plan` and `check`. Prepare the overlay in the project's style. Use `check --out` to create a validated copy. Files are limited to 2 MiB each. Exit 0 means no blocking findings, 1 indicates failed checks and 2 indicates an input or output error. Inspect `review` even on success.

## On-device review

Choose a [BCP 47 language tag](https://www.w3.org/International/questions/qa-choosing-language-tags) appropriate to the audience. Keep complete [default resources](https://developer.android.com/guide/topics/resources/localization). Check Android qualifiers, fallback and actual consumption of dynamic resources.

Preserve [placeholder identity and styling](https://developer.android.com/guide/topics/resources/string-resource). Use the project's [ICU parser](https://unicode-org.github.io/icu/userguide/format_parse/) for nested plural and select messages. Check units, currency and time zone at runtime.

Test [pseudolocales](https://developer.android.com/guide/topics/resources/pseudolocales), start/end layout, mixed-direction paths, directional icons and reading order. Measurements use ordinary TextPaint and linear scaling. Inspect real fonts, Compose constraints, truncation and touch targets on screen.
