package com.fongmi.android.tv.db.dao;

import androidx.room.Dao;
import androidx.room.Query;

import com.fongmi.android.tv.bean.History;

import java.util.List;

@Dao
public abstract class HistoryDao extends BaseDao<History> {

    @Query("SELECT * FROM History")
    public abstract List<History> findAll();

    @Query("SELECT * FROM History WHERE cid = :cid ORDER BY createTime DESC LIMIT 500")
    public abstract List<History> find(int cid);

    /** 全局历史展示用：最近 500 条。备份仍走 findAll() 全量，不受此限。 */
    @Query("SELECT * FROM History ORDER BY createTime DESC LIMIT 500")
    public abstract List<History> findRecent();

    /** 写入后清理：每个配置只保留最近 limit 条，超出删最旧。收藏表不在此列。 */
    @Query("DELETE FROM History WHERE cid = :cid AND `key` NOT IN (SELECT `key` FROM History WHERE cid = :cid ORDER BY createTime DESC LIMIT :limit)")
    public abstract int trim(int cid, int limit);

    @Query("SELECT COUNT(*) FROM History WHERE cid = :cid")
    public abstract int count(int cid);

    /**
     * 播放中周期轻量写入：只更新进度三列（position/duration/createTime）。
     * {@code updateTime} 是 transient 字段不落库，持久化的更新时间就是 createTime
     * （播放页每秒把 createTime 刷新为当前时间）。行不存在时返回 0，调用方回落全量 save；
     * 行已被删除时同样返回 0，绝不靠这条 UPDATE 把记录复活。
     */
    @Query("UPDATE History SET position = :position, duration = :duration, createTime = :createTime WHERE cid = :cid AND `key` = :key")
    public abstract int updateProgress(int cid, String key, long position, long duration, long createTime);

    @Query("SELECT * FROM History WHERE cid = :cid")
    public abstract List<History> findAll(int cid);

    @Query("SELECT * FROM History WHERE cid = :cid AND `key` = :key")
    public abstract History find(int cid, String key);

    @Query("SELECT * FROM History WHERE cid = :cid AND vodName = :vodName ORDER BY createTime DESC")
    public abstract List<History> findByName(int cid, String vodName);

    @Query("SELECT * FROM History WHERE cid = :cid AND `key` LIKE :keyPrefix || '%' ORDER BY createTime DESC")
    public abstract List<History> findByKeyPrefix(int cid, String keyPrefix);

    /**
     * 按 siteKey 精确取该站点的历史，最新的在前。
     *
     * <p>为什么用 {@code substr} 而不是 {@code LIKE}：`key` 是
     * {@code siteKey@@@vodId@@@cid}，而 siteKey 可能含 {@code %} 或 {@code _}
     * （SQL LIKE 的通配符）。用 {@code LIKE} 会让 {@code csp_a} 误命中
     * {@code csp_ab}，也会让含 {@code %} 的 siteKey 命中整个表。
     * {@code substr} 是精确前缀比较，无通配语义。
     *
     * <p>前缀必须由调用方带上分隔符（{@code siteKey + "@@@"}），否则
     * {@code csp_a} 仍会命中 {@code csp_ab@@@...}。
     */
    @Query("SELECT * FROM History WHERE cid = :cid AND substr(`key`, 1, length(:keyPrefix)) = :keyPrefix ORDER BY createTime DESC LIMIT :limit")
    public abstract List<History> findBySiteKey(int cid, String keyPrefix, int limit);

    @Query("SELECT * FROM History WHERE cid = :cid AND tmdbId = :tmdbId AND tmdbId > 0 ORDER BY createTime DESC")
    public abstract List<History> findByTmdbId(int cid, int tmdbId);

    @Query("SELECT * FROM History WHERE cid = :cid AND tmdbId = :tmdbId AND LOWER(TRIM(mediaType)) = :mediaType AND tmdbId > 0 ORDER BY createTime DESC")
    public abstract List<History> findByTmdbIdentity(int cid, String mediaType, int tmdbId);

    @Query("SELECT * FROM History WHERE tmdbId = :tmdbId AND LOWER(TRIM(mediaType)) = :mediaType AND tmdbId > 0 ORDER BY createTime DESC")
    public abstract List<History> findByTmdbIdentity(String mediaType, int tmdbId);

    @Query("DELETE FROM History WHERE cid = :cid AND `key` = :key")
    public abstract int delete(int cid, String key);

    @Query("DELETE FROM History WHERE cid = :cid AND `key` LIKE :keyPrefix || '%'")
    public abstract int deleteByKeyPrefix(int cid, String keyPrefix);

    @Query("DELETE FROM History WHERE cid = :cid")
    public abstract int delete(int cid);

    @Query("DELETE FROM History")
    public abstract int delete();
}
