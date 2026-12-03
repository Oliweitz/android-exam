package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.workshop

/**
 * 工坊保存后的跨页面结果契约（声场页据此刷新预设）。
 *
 * 流程：工坊保存预设 → WorkshopFragment 用 [KEY] 调 setFragmentResult
 * → 声场页的 FragmentResultListener 读取 [PRESET_ID] → 应用新预设。
 *
 * 用常量而不是各页面各写字符串，避免拼写错误导致结果静默丢失。
 */
object WorkshopResult {
    /** FragmentResult 的请求 key。 */
    const val KEY = "workshop_result"

    /** Bundle 中保存预设 id 的字段名。 */
    const val PRESET_ID = "preset_id"
}
