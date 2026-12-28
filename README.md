# Localization · 为当前工程做本地化

在 Vivy 中选择盘点、更新或检查，填入目标语言标签，把任务带入聊天。确认草稿后再发送。没有指定语言时先看工程设置，目标不明时不写入。产品不包含预制译文包，也不把设备界面语言当作翻译目标。

[页面](evidence/page.png) · [聊天草稿](evidence/draft.png) · [验收记录](QA.md) · [设计与依赖](DESIGN.md)

## 在手机上安装

1. 使用已测基线 Vivy 592.1。在私有仓获取 [localization.patch.txt](dist/localization.patch.txt) 原文件。0.1.0 补丁 SHA-256 为 `cbfbd2f2f0b733e1d9faa2b6408084eb697ec55ea1fa463e8aa34019aa16ac21`。
2. 在 Vivy 自身工程中进入 Skills → Skill Creator → Import and manage skills → Choose file。审阅源码和引用。原生模块与 Vivy 同权限，仅在信任来源时选择 Verify and build update，经系统确认后核对安装回执。
3. 新开聊天，进入 Skills → Localization，选择任务。也可以直接要求 Agent「只盘点当前项目，列出语言资源、缺失的键和需要人工核对的硬编码文本，不要改文件」。切换到外部工程后核对当前任务能否发现 localization 及正确版本。
4. 工程引用通过 `.skill/skills.json` 管理，合并 `"localization":"0.1.0"` 时保留其他键。停用用 false。彻底移除需审阅引用和模块源码并重新构建。更新不要把同名原生模块当作新包重复导入。

## Agent 工具

用 `core_info(member="localization", refresh=true)` 核对当前授权和动作。通过 `skill_call` 指定 namespace 为 localization。用 resource 及参数 `{"name":"workflow"}` 读取流程。字符串字段只传此次任务允许处理的内容。

| 动作 | 参数 | 返回 |
| --- | --- | --- |
| discover | 可选 prefix 目录、offset | 当前工程 revision、候选路径、类型、内联匹配次数。按 next 翻页，版本改变重新开始 |
| profile | locale | Android ICU 复数类别、方向、数字和固定 UTC 日期样例 |
| review | source、candidate，可选 term | 空值、常见格式参数、必需词、双向控制符和人工检查提示 |
| measure | text、locale、width、size、scale、lines | 在指定 dp 宽度、sp 字号、缩放与行数限制下估算行数、高度与溢出 |

四项均只读。Agent 读取相关上下文、起草译文，使用目标工程已有编辑与 Git 流程提交可审核差异。工程不支持动态资源时先评估加载接口与回退。没有自动翻译服务、后台监听或隐式安装。工具只能在当前宿主提供的工程快照内发现文件。

## 桌面与 CI

Python 3.9+，仅标准库。脚本随仓库提供，手机补丁不包含 Python 环境。命令中的变量均由目标工程指定。plan 输出原文，按项目数据要求保存。

```sh
python3 tools/localize.py discover "$ROOT"
python3 tools/localize.py plan "$SOURCE" --target "$TARGET" --baseline "$OLD_SOURCE" --locale "$TAG"
python3 tools/localize.py generate "$SOURCE" "$TARGET" "$REVIEWED" --baseline "$OLD_SOURCE" --locale "$TAG" --glossary "$TERMS" --out "$NEW"
python3 tools/localize.py check "$SOURCE" "$NEW" --baseline "$OLD_SOURCE" --previous "$TARGET" --locale "$TAG" --glossary "$TERMS"
```

- 首次建表可用空 JSON 对象作为目标，省略 baseline 和 previous。无术语表时省略 glossary。术语表是源词到必需目标词的 JSON 映射，按区分大小写的子串匹配。
- plan 提供源与目标摘要、缺失和变化条目、删除与额外键。生成步骤只接受 JSON 字符串表。将计划的 locale、sourceDigest、targetDigest 连同 entries 写入审校文件，entries 从任务的 JSON Pointer 键映射到核准译文，键集须完全一致。先单独复核删除。校验成功只创建新文件，保留其他键的译文值，不保留 JSON 原始排版。
- Android 纯文字 XML 支持 plan、check。由 Agent 按原项目风格起草覆盖文件，再用 check 检查并可用 --out 新建副本。混合资源、复杂 ICU 和其他格式需原生工具复核。单文件上限 2 MiB。返回 0 表示无阻断项，仍要核对 review。1 表示校验不通过，2 表示输入或输出错误。

详见 [许可](LICENSE) 与 [第三方说明](NOTICE.md)。
