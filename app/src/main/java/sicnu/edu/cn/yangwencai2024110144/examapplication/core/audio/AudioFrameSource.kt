package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.flow.StateFlow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame

/**
 * 音频帧源契约（第 1 周冻结的共享接口，签名变更需团队同意）。
 * 实现由侍家豪（A）在 core/audio 下提供：
 *   - 播放声场：[FrameSourceManager]（PCM 直采 → Visualizer → 合成降级）
 *   - 麦克风声场：[MicFrameSource]
 *
 * 约定：帧发布后数组内容不再修改；消费者需兼容任意长度与任意帧率。
 */
interface AudioFrameSource {

    /** 最新一帧音频快照；尚未产生数据时为 null 或 [AudioFrame.EMPTY] */
    val frames: StateFlow<AudioFrame?>

    /** 当前数据源是否可用（如 Visualizer 未绑定、麦克风无权限时为 false） */
    val isAvailable: Boolean

    /** 启动采集与产出循环（重复调用应幂等） */
    fun start()

    /** 停止采集并释放硬件资源（重复调用应幂等） */
    fun stop()
}
