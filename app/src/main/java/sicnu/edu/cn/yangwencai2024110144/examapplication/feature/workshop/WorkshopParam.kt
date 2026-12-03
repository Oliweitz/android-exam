package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.workshop

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams

/** 工坊里可由滑杆实时调节的 6 个参数。 */
enum class WorkshopParam {
    SENSITIVITY,
    SMOOTHING,
    DENSITY,
    GLOW,
    LINE_WIDTH,
    MOTION
}

/** 单点更新并夹取，坏输入不会进入渲染层。 */
fun VisualParams.withParam(param: WorkshopParam, value: Float): VisualParams =
    when (param) {
        WorkshopParam.SENSITIVITY -> copy(sensitivity = value)
        WorkshopParam.SMOOTHING -> copy(smoothing = value)
        WorkshopParam.DENSITY -> copy(density = value)
        WorkshopParam.GLOW -> copy(glow = value)
        WorkshopParam.LINE_WIDTH -> copy(lineWidth = value)
        WorkshopParam.MOTION -> copy(motion = value)
    }.clamped()

fun VisualParams.valueFor(param: WorkshopParam): Float = when (param) {
    WorkshopParam.SENSITIVITY -> sensitivity
    WorkshopParam.SMOOTHING -> smoothing
    WorkshopParam.DENSITY -> density
    WorkshopParam.GLOW -> glow
    WorkshopParam.LINE_WIDTH -> lineWidth
    WorkshopParam.MOTION -> motion
}
