package app.vivy.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun LocalizationPage(host: Main) {
    val zh = LocalConfiguration.current.locales[0].language == "zh"
    fun t(en: String, cn: String) = if (zh) cn else en
    val draft = remember(host) { host.skills.workspace.chatDraft() }
    var task by rememberSaveable { mutableIntStateOf(0) }
    var input by rememberSaveable { mutableStateOf("") }
    val tag = remember(input) {
        val raw = input.trim()
        if (raw.isEmpty()) "" else runCatching {
            require(raw.length <= 80)
            val locale = Locale.Builder().setLanguageTag(raw).build()
            require(locale.language.isNotEmpty())
            locale.toLanguageTag()
        }.getOrNull()
    }
    val choices = listOf(
        t("Find untranslated text", "查找未翻译的内容"),
        t("Update translations", "补齐和更新译文"),
        t("Check text and layout", "检查文本和排版")
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SkillTitle(t("Localize this project", "为当前工程做本地化"))
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            choices.forEachIndexed { index, label ->
                Row(
                    Modifier.fillMaxWidth().selectable(
                        selected = task == index, role = Role.RadioButton,
                        onClick = { task = index }
                    ).heightIn(min = 52.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RadioButton(selected = task == index, onClick = null)
                    Text(label, Modifier.weight(1f), fontWeight = if (task == index) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val label = t("Target locale (optional)", "目标语言（选填）")
            Text(label, fontWeight = FontWeight.Medium)
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                placeholder = { Text(t("Language tag", "语言标签")) },
                isError = tag == null
            )
            if (tag == null) Text(
                t("Use one BCP 47 tag, such as pt-BR.", "请填写一个 BCP 47 标签，如 pt-BR。"),
                color = MaterialTheme.colorScheme.error
            ) else SkillNote(t("Leave blank to use project settings.", "留空时按工程设置处理。"))
        }
        Button(
            onClick = {
                val target = if (tag.isNullOrEmpty())
                    t("Use the project's target locales. If unclear, ask before writing.",
                        "按工程已有目标语言处理，不明确时先向我确认再写入。")
                else t("Target locale is $tag.", "目标语言为 $tag。")
                val instruction = when (task) {
                    1 -> t("Generate missing translations and update changed strings. Preserve existing reviews, terminology and placeholders. Verify the changes and show the diff.",
                        "补齐缺失译文，更新源文有变化的条目。保留已有审校结果、术语和占位符。验证后展示差异。")
                    2 -> t("Check placeholders, plural forms, dates, direction and layout. Report evidence and untested cases. Do not change files.",
                        "检查占位符、复数、日期、文字方向和排版。列出证据和未测项。不要修改文件。")
                    else -> t("List language resources, missing keys and hardcoded interface text with file locations. Do not change files.",
                        "列出语言资源、缺失的键和写在源码里的界面文字，标明文件位置。不要修改文件。")
                }
                draft(t("Use the localization Skill for this project. ", "请用 localization 技能处理当前工程。") + target + " " + instruction)
            },
            enabled = tag != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text(t("Add to chat draft", "带入聊天草稿")) }
    }
}
