package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.workshop

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams

/**
 * 工坊里可由滑杆实时调节的 6 个参数。
 *
 * 这里刻意用枚举而不是字符串：UI 绑定、ViewModel 更新与单测都共享同一组 key，
 * 后续新增参数时编译器会强制补齐 when 分支。
 */
enum class WorkshopParam {
    /** 灵敏度：音频电平对视觉振幅/亮度的影响。 */
    SENSITIVITY,

    /** 平滑度：电平 attack/release 与频谱平滑强度。 */
    SMOOTHING,

    /** 密度：粒子数量、频谱层透明度。 */
    DENSITY,

    /** 光晕：光晕层数/宽度/透明度。 */
    GLOW,

    /** 线宽：主线条粗细。 */
    LINE_WIDTH,

    /** 动效：呼吸、旋转、粒子漂移等自发运动幅度。 */
    MOTION
}

/**
 * 单点更新并夹取，坏输入不会进入渲染层。
 *
 * 只改一个字段（copy），其余参数保持不变；最后统一 `clamped()`，
 * 因此滑杆即使传入越界值也不会破坏视觉契约。
 */
fun VisualParams.withParam(param: WorkshopParam, value: Float): VisualParams =
    when (param) {
        WorkshopParam.SENSITIVITY -> copy(sensitivity = value)
        WorkshopParam.SMOOTHING -> copy(smoothing = value)
        WorkshopParam.DENSITY -> copy(density = value)
        WorkshopParam.GLOW -> copy(glow = value)
        WorkshopParam.LINE_WIDTH -> copy(lineWidth = value)
        WorkshopParam.MOTION -> copy(motion = value)
    }.clamped()

/** 反向读取：UI 同步滑杆位置/单测断言时，从参数对象取回该枚举对应值。 */
fun VisualParams.valueFor(param: WorkshopParam): Float = when (param) {
    WorkshopParam.SENSITIVITY -> sensitivity
    WorkshopParam.SMOOTHING -> smoothing
    WorkshopParam.DENSITY -> density
    WorkshopParam.GLOW -> glow
    WorkshopParam.LINE_WIDTH -> lineWidth
    WorkshopParam.MOTION -> motion
}
