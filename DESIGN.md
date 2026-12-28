# 设计依据与工程边界

## 从资源到可验证的界面

1. 以当前提交及项目约定确定源语言、目标人群、地区和书写系统。遵循 [BCP 47 标签选择](https://www.w3.org/International/questions/qa-choosing-language-tags)，仅在有区分意义时添加地区和脚本。Android Locale.Builder 核对语法，桌面 CLI 仅筛查标签形状。仍需检查产品声明、设备支持与回退顺序。
2. [Android 本地化](https://developer.android.com/guide/topics/resources/localization) 保留完整无限定资源。地区覆盖使用项目已有 values 目录约定，BCP 47 限定符与语言标签分开处理。动态加载必须有消费方。Vivy 中先区分页面文案、Manifest 描述、模型指令、代码协议和不可翻译品牌。硬编码候选需回到调用点审阅。
3. 遵循 [Android 字符串资源](https://developer.android.com/guide/topics/resources/string-resource) 的转义、样式和位置参数。术语按概念、上下文、禁译项、品牌及大小写管理。CLI 术语表只检查字面匹配。复数按目标语言核对，other 不能覆盖所有审校需求。含嵌套 plural/select 的消息交给项目的 ICU 解析器。保留变量身份，不能只数变量总量。
4. [ICU 格式化](https://unicode-org.github.io/icu/userguide/format_parse/) 在运行时处理日期、数字和单位。明确时区、币种和计量单位，避免固定日期排列与字符串拼接。profile 只演示固定时刻与数字，具体日历和数据版本随设备而变。
5. 采用 start/end 和逻辑布局，检查方向性图标、数字混排、路径隔离及朗读顺序。用 [Android 伪语言](https://developer.android.com/guide/topics/resources/pseudolocales) 筛查未抽取文本、扩展和双向显示。measure 基于普通 TextPaint 及线性缩放，不含定制字体、Compose 修饰符、Android 非线性大字策略或实际屏幕约束。最终要看实屏、截断和交互。

## #013 依赖与演进

- Android 原生工具与页面使用 schema 2、hostApi 1、SkillModule、SkillPages、SkillWorkspace 和 SkillGuide。现有能力足够。Creator 核对来源与补丁后将模块编入工程，未增加宿主专用接口。工具只读，不接管编辑、Git 或模型路由。
- Agent 先发现任务实际可用的能力，检查版本和目标。discover 只输出路径、计数和版本，目录匹配是启发式。目录翻页需复核修订。文件读取、写入、编译、回滚遵循目标工程权限。未启用的工程引用不能靠同名工具替代。
- 数据包只适合宿主或 Skill 已有加载路径的指南、资源。584.1 以来纯数据导入不允许 members。不要把术语、依赖与权限塞入该字段，也不借 requires 自动安装。工具本身没有远程依赖。桌面 CLI 可在工程或 CI 独立调用，未假设手机具备 Python。
- 工程保留一个 Git 历史。将抽取与消费方、语言覆盖、审校记录按可复核差异提交，不按语言长期分叉。源和目标摘要变化后重新规划。任何缺失的加载器、字体、主题或宿主能力单列源码变更，与可拔插内容分开评审。
