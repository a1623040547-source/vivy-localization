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

In a [Vivy](https://github.com/a1623040547-source/Vivy) source project, send this request in chat. Review the changes before installing the updated host. Native Skills run with Vivy’s permissions.

> Add the Localization Skill from https://github.com/a1623040547-source/vivy-localization

The Skills search field looks for pages already on the device. For a repository review, see the [manifest](application/skills/localization/skill.json) and [source](application/skills/localization/).

For a desktop inventory, use Python 3.9 or later. No additional packages are required.

```sh
python3 tools/localize.py discover "$ROOT"
```

[Agent tools and resource workflow](DESIGN.md) · [Compatibility and tests](QA.md) · [License](LICENSE) · [Third-party notices](NOTICE.md)

## License

Original work is available under [MITNC-1.0](LICENSE). It excludes certain parties and is not OSI-approved. Third-party terms still apply.
