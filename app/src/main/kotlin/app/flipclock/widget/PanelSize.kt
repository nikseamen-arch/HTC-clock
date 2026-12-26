package app.flipclock.widget

/** Делит высоту крупного виджета между часами и нижней панелью. */
object PanelSize {
    const val HEIGHT_MIN = 70
    const val HEIGHT_MAX = 140
    const val TEXT_MIN = 70
    const val TEXT_MAX = 140

    /**
     * В разметке веса 65 (часы) / 5 (зазор) / 30 (панель), а RemoteViews умеет менять
     * только высоту: заданная часам или панели добавка сдвигает это деление.
     */
    class Split(val clockBase: Float, val panelBase: Float, val clock: Float, val panel: Float)

    fun split(height: Float, percent: Int): Split {
        val panel = height * 0.30f * percent.coerceIn(HEIGHT_MIN, HEIGHT_MAX) / 100f
        val clockBase = (height - panel / 0.30f).coerceAtLeast(0f)
        val panelBase = ((panel - height * 0.30f) / 0.70f).coerceAtLeast(0f)
        val clock = clockBase + (height - clockBase - panelBase) * 0.65f
        return Split(clockBase, panelBase, clock, panel)
    }
}
