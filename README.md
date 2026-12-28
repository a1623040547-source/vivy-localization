# Localization for Vivy

Localization helps you find translatable text in the current project, review translations and flag layout problems before building an Android app. It includes a Vivy Skill and an optional Python tool for reviewing resource changes.

## In Vivy

Open **Skills → Localization**, choose an inventory, update or review task, and enter the target language tag if known. Review the [chat draft](evidence/draft.png) before sending it. You can also ask directly in a project chat.

> Find missing translation keys and hard-coded labels in this project. Leave the files unchanged.

The Skill reads project data. The Agent proposes translations and uses the project’s normal editing tools for changes. If the target language is unclear, resolve it before editing. The device language alone does not establish the target.

| [Task selection](evidence/page.png) | [Language tag](evidence/locale.png) |
| --- | --- |
| ![Localization tasks in Vivy](evidence/page.png) | ![A valid pt-BR locale](evidence/locale.png) |

## Setup

Import the [compiled Skill source](dist/localization.patch.txt) through Skill Creator in a compatible Vivy source project. Review the source and project references before building the update. Native modules run with Vivy’s permissions. Verify the installed version in a new chat.

For a desktop inventory, use Python 3.9 or later. No additional packages are required.

```sh
python3 tools/localize.py discover "$ROOT"
```

[Agent tools and resource workflow](DESIGN.md) · [Compatibility and tests](QA.md) · [License](LICENSE) · [Third-party notices](NOTICE.md)
