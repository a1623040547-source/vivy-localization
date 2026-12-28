# 许可与来源

本工程沿用 Vivy 的自定义 MITNC-1.0，详见 LICENSE。仅在私有开发仓交付。与宿主一起构建、分发时须保留宿主许可及第三方声明。

- 对接 [Vivy 592.1](https://github.com/a1623040547-source/Vivy/tree/732131a)。测试服务在运行时导入该独立检出的 bench/device/steer_provider.py。仓库不包含宿主、密钥、SDK 或安装包。
- 手机端复用宿主 Compose 与系统的 Android ICU、StaticLayout。桌面脚本仅使用 Python 标准库，资源编译测试调用已安装的 Android SDK。没有捆绑语言数据库、模型或在线翻译服务。
- 测试字符串为合成数据。图标与页面为本项目实现。截图只来自独立空白模拟器。
