# #031 · 0.1.0 验收

## 已装版本

- 独立工程和空白 LocaleQA AVD，Android 15 API 35 ARM64，240 dpi。原版 Vivy 592 来自团队发布产物，SHA-256 为 `38a33b26c1b66d03258a6ccaaa5ad2dbbe9b3bc8bac9d0bd8f20595afa3198b8`。规范 592.1，独立源码检出 732131a54e4927de840382d7598448374ca39487。主 Vivy 和 Reach 均未写入。
- 从 Skills → Skill Creator → Import and manage skills → Choose file [核对补丁](evidence/review.png)。实际选择信任并构建，在隔离系统设置许可 Vivy 作为安装来源。[手机内更新成功](evidence/installed.png)。系统回读安装者 app.vivy.android.dev，593 是这台测试机本地构建号。Creator 检查 dataOnly=false、hostChanges=false、6 项变化，拒绝错误 hostApi、重复 ID 和被修改的规范响应。
- 回读完整 APK 的 adb 传输中断，改在设备上从已装 APK 解出 assets/source.json，设备与 Mac SHA-256 均为 `a26110a82cc8f2ce20c290b737627b226be2a403b34677c5a966056092a81585`。把该文件以原路径放入临时 ZIP，运行宿主 bench/skill_discovery.py 的 installed 参数，得到 Installed source matched 310。验证覆盖嵌入源码。已装 APK 自身的设备端摘要为 `8ef607d59facdcb40594258ad422eb1896566f4ca5c8fa378186eb53ddbcd038`。

## 使用入口与实测

1. 进入 [Skills → Localization](evidence/page.png)。默认盘点。[非法标签](evidence/invalid.png) pt_BR 显示错误且按钮禁用。[修正](evidence/locale.png)为 pt-BR 后恢复。选择 Check text and layout，点 Add to chat draft 只生成[可编辑草稿](evidence/draft.png)。实际点击发送才开始调用。此处验证任务入口，协议脚本的样本语言由测试固定，与草稿目标无关。
2. [首轮回执](evidence/chat.png)期间 adb reverse 中断，恢复后完成。第二轮再次丢失转发，停止该轮。改用 Android 模拟器宿主别名 10.0.2.2 和匹配测试证书，重新从新聊天进入页面，留空目标语言、选择排版检查、带入并手动发送。[独立完整一轮](evidence/chat-direct.png)用时 7 秒，无需手动重连。使用本地 Chat Completions 测试端，真实宿主 Agent 工具调度，模型决定由脚本替代。没有连接真实账号或付费模型。
3. 依次调用 core_info 和 7 次 skill_call。workflow 读到 4 项，discover 在 application/skills 范围内返回 34 个候选文件，profile 对 ar-EG 返回 RTL、6 类复数、当地数字和 UTC 日期。review 识别 %1$d 被替换为 %1$s，修正后问题为空。measure 对 110dp、18sp、1.8 倍字号的德语样例返回 5 行、196dp、超出单行限制，对 260dp、16sp 的混排阿拉伯语样例返回 1 行、22dp、无溢出。
4. 设计与独立复核分工。独立复核核对了当前宿主 JS 清单、入口及截图。[320dp](evidence/narrow.png) 下选项无重叠，[键盘展开后滚动](evidence/keyboard.png)可见输入框及按钮。[1.6 倍大字](evidence/large.png)下标题和选项换行，[滚动后](evidence/scroll.png)按钮可达。收尾恢复 720×1440 与 1.0 倍字体，删除测试连接，关闭本地服务，核对安装来源恢复 deny，关闭 LocaleQA。

## 工程与资源

原版独立检出运行 discover 得到 11 个 Skill、2 个 Skill 文档资源、155 个含内联候选的文件、1 个 JSON 候选、1 个 Android 资源文件和 18 个无法归类的文件。vi_brand.xml 内 2 个字符串均禁止翻译。候选文件数不能当作待翻译条数。外部技能自身查出清单、文档和内联页面各 1 个。首次盘点漏掉 t(...) 与文档，新增失败用例后修复。

10 项 Python 单测通过，覆盖增量生成、摘要过期、键范围、术语、占位符、XML、拒绝覆盖、资源盘点等。临时 Android 样例经 check 生成法语与阿拉伯语覆盖副本，AAPT2 compile --pseudo-localize 和 link 通过，dump 确认 fr、ar、en-rXA 和 ar-rXB 存在。未把样例发布到产品包。

## 复核命令

HOST 为可信 Vivy 592.1 源码，J 为 org.json 20240303 JAR。仅对隔离测试机运行。Android 资源测试需要 SDK 36 和 Build Tools 36.0.0。

```sh
python3 tools/package.py --check
python3 -B -m unittest discover -s tests -v
python3 -B tests/android_resources.py
python3 -B tools/localize.py discover "$HOST"
python3 -B tools/localize.py discover application/skills
python3 "$HOST/bench/skill_discovery.py" "$J" "$APK" dist/localization.patch.txt "$INSTALLED"
```

在全新无账号模拟器以一次性 TLS 证书复核工具。使用仅测试用的 Custom 连接、模型 Iris、无价值测试口令、端点 `https://10.0.2.2:39746/v1/chat/completions`，Advanced 填入下列摘要，禁止接入用户会话。服务只监听主机回环。

```sh
umask 077
mkdir -p .lab
openssl req -newkey rsa:2048 -x509 -nodes -days 2 -subj /CN=10.0.2.2 -addext subjectAltName=IP:10.0.2.2 -keyout .lab/direct.key -out .lab/direct.crt
openssl x509 -in .lab/direct.crt -outform DER | shasum -a 256
python3 -B tests/chat_probe.py "$HOST" .lab/direct.crt .lab/direct.key
```

未验证真实模型自主翻译或审校、全应用 RTL 镜像、大字与键盘同时展开、真机字体和各厂商 ROM。未向真实项目写译文。外部工程在桌面验证了独立 Skill 和通用资源格式，手机实测限 Vivy 当前工程。
