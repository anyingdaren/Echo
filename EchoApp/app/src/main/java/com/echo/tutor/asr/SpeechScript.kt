package com.echo.tutor.asr

/**
 * 识别结果的"文字体检"。v0.8.3 起的强规则：**只接受中文和英语**。
 *
 * 为什么需要它：SenseVoice 是多语种模型，`language = "auto"` 时偶尔会把噪音听成
 * 日文假名、韩文甚至西里尔字母。那些结果既不是用户说的，也没法批改，
 * 直接拿去问模型只会得到一堆"听不清"。与其让模型猜，不如在本地先挡掉。
 *
 * 为什么不把 model 的 language 直接改成 "zh" 或 "en"：它只有单语种档位，
 * 没有"中英双语"这一档。改单语种会把另一门语言直接吃掉——
 * 而这套 App 的核心场景恰恰是**中英混说**（想不起的词用中文顶上）。
 */
object SpeechScript {

    enum class Kind {
        /** 纯英文，或中英混排 */
        OK,
        /** 句子里有汉字：不是错误，是"想不起那个词"，要老师给正确说法 */
        HAS_CHINESE,
        /** 出现日文/韩文等第三种文字：基本可以断定是识别错了 */
        NOT_CN_EN,
    }

    fun kind(text: String): Kind {
        var chinese = false
        for (ch in text) {
            when {
                // 日文假名（含片假名长音符）
                ch in '\u3040'..'\u30FF' -> return Kind.NOT_CN_EN
                // 韩文
                ch in '\u1100'..'\u11FF' || ch in '\u3130'..'\u318F' || ch in '\uAC00'..'\uD7AF' ->
                    return Kind.NOT_CN_EN
                // 其它明显不属于中英的文字
                ch in '\u0370'..'\u03FF' -> return Kind.NOT_CN_EN // 希腊
                ch in '\u0400'..'\u04FF' -> return Kind.NOT_CN_EN // 西里尔
                ch in '\u0590'..'\u05FF' -> return Kind.NOT_CN_EN // 希伯来
                ch in '\u0600'..'\u06FF' -> return Kind.NOT_CN_EN // 阿拉伯
                ch in '\u0900'..'\u097F' -> return Kind.NOT_CN_EN // 天城文
                ch in '\u0E00'..'\u0E7F' -> return Kind.NOT_CN_EN // 泰文
                // 汉字（含扩展 A 与「〇」）
                ch in '\u3400'..'\u4DBF' || ch in '\u4E00'..'\u9FFF' || ch == '\u3007' -> chinese = true
            }
        }
        return if (chinese) Kind.HAS_CHINESE else Kind.OK
    }
}
