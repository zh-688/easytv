package com.fongmi.android.tv.bean;

/**
 * 观影记录实体的只读消费视图。
 *
 * <p>存在的理由：引用实体类的 50 个文件里，多数只需要它的**数据**，
 * 不需要它的**行为**（查库/合并/删除/复制）或写入面。把数据画成一个窄接口，
 * 让这些调用方依赖契约而不是实体，实体本身仍可自由演进。
 *
 * <p>因为实体本身实现了本接口，把某个方法的参数从实体类型放宽成本接口
 * 对**所有既有调用方是无感的**——它们传的仍是实体，向上转型恒成立。
 * 集合参数则用 {@code List<? extends HistoryView>}，同样接受既有的实体列表。
 * 这就是本接口能让调用面真正收窄、却不必一次性改完的原因。
 *
 * <p>{@link #identity()} 与实体的 {@code @PrimaryKey} 恒等，且**逐字**相等；
 * 这条恒等由 {@code HistoryViewContractTest} 锁死。契约刻意**不**暴露
 * {@code getKey()}——存储键是持久化细节，消费方要的是身份。
 *
 * <p>接口无 setter、无 static 方法：它只描述「能读到什么」，不描述「能改成什么」。
 */
public interface HistoryView {

    /** 与实体的存储键逐字相等；身份而不是键名，是消费方该依赖的东西。 */
    String identity();

    String getVodName();

    String getMediaType();

    int getCid();

    String getSiteKey();

    String getVodId();

    long getPosition();

    long getDuration();

    int getPlayer();

    String getYear();

    Flag getFlag();

    // ------------------------------------------------------------------
    // 以下为只读扩展成员。加进来不是因为「调用次数多」，而是因为只读消费者
    // 真的需要它们：没有这些方法，那些文件就只能继续持有实体类型，收窄失效。
    // 全部只读，接口仍然没有 setter、没有 static 方法。
    // ------------------------------------------------------------------

    String getVodPic();

    String getVodFlag();

    String getVodRemarks();

    String getEpisodeUrl();

    Episode getEpisode();

    String getSourceBindingKey();

    long getUpdateTime();

    /** 有可保存的播放位置（{@code getPosition() > 0}）。 */
    boolean canSave();

    /** 记录创建时间（毫秒）。 */
    long getCreateTime();

    /** 用户设置的播放倍速（{@code History} 落库值）。 */
    float getSpeed();

    /** 用户是否显式改过倍速（含 {@code speedOverride} 标记）。 */
    boolean hasUserSpeed();

    /** 横版封面 URL（列表/详情用）。 */
    String getWallPic();

    String getTypeName();
    String getArea();
    String getActor();
    String getDirector();

}
