package com.studyapp.core

data class StepperStep(val from: Int, val to: Int, val title: String, val text: String)   // from/to are 1-based inclusive; 0 = nothing highlighted
data class StepperModel(val id: String, val title: String, val lang: String, val code: String, val steps: List<StepperStep>)
data class QuizQ(val q: String, val options: List<String>, val answer: Int, val why: String)   // answer -1 = unscored
data class QuizModel(val id: String, val title: String, val questions: List<QuizQ>)
data class TabModel(val label: String, val blocks: List<Block>)
data class TabsModel(val id: String, val tabs: List<TabModel>)

data class StepperBlock(val m: StepperModel) : Block()
data class QuizBlock(val m: QuizModel) : Block()
data class TabsBlock(val m: TabsModel) : Block()

/** Builds interactive block models. Returns null when a block has too little data, so the viewer falls back to Markdown. */
object Interactive {
    fun lineCount(code: String): Int = if (code.isEmpty()) 0 else code.split('\n').size

    fun stepper(o: JObj): StepperModel? {
        val code = o.s("code") ?: return null
        val n = lineCount(code)
        val steps = (o.a("steps") ?: return null).mapNotNull { v ->
            val s = v as? JObj ?: return@mapNotNull null
            val ln = s.a("lines")?.map { it.intOrNull() }
            var from = 0; var to = 0
            if (ln != null && ln.size >= 1 && ln[0] != null) {
                from = ln[0]!!.coerceIn(1, maxOf(1, n))
                to = (ln.getOrNull(1) ?: from).coerceIn(from, maxOf(from, n))
            }
            StepperStep(from, to, s.s("title") ?: "", s.s("text") ?: "")
        }
        if (steps.isEmpty() || n == 0) return null
        return StepperModel(o.s("id") ?: "", o.s("title") ?: "", (o.s("lang") ?: "text").lowercase(), code, steps)
    }

    fun quiz(o: JObj): QuizModel? {
        val qs = (o.a("questions") ?: return null).mapNotNull { v ->
            val q = v as? JObj ?: return@mapNotNull null
            val opts = (q.a("options") ?: emptyList()).mapNotNull { it.text() }
            if (opts.size < 2) return@mapNotNull null
            val a = q.map["answer"].intOrNull()
            QuizQ(q.s("q") ?: q.s("question") ?: "", opts, if (a != null && a in opts.indices) a else -1, q.s("why") ?: "")
        }
        if (qs.isEmpty()) return null
        return QuizModel(o.s("id") ?: "", o.s("title") ?: "", qs)
    }

    fun tabs(o: JObj): TabsModel? {
        val tabs = (o.a("tabs") ?: return null).mapNotNull { v ->
            val t = v as? JObj ?: return@mapNotNull null
            TabModel(t.s("label") ?: "Tab", NoteParser.blockList(t.a("blocks") ?: emptyList()))
        }
        if (tabs.isEmpty()) return null
        return TabsModel(o.s("id") ?: "", tabs)
    }

    /** How many answers were right, ignoring unscored questions. */
    fun score(m: QuizModel, chosen: Map<Int, Int>): Pair<Int, Int> {
        val scored = m.questions.withIndex().filter { it.value.answer >= 0 }
        return scored.count { chosen[it.index] == it.value.answer } to scored.size
    }
}
