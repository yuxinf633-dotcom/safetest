package com.netclass.library.server.reservation;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;
import java.util.Optional;

/**
 * 预约仓库接口。
 *
 * <p>封装预约记录的创建、查询、列表展示和馆员分配。</p>
 */
public interface ReservationRepository {

    /** 读者预约一本书，创建 WAITING 状态记录。 */
    long create(String userId, int bookId);

    /** 按预约 ID 查询。 */
    Optional<ReservationEntity> findById(long reservationId);

    /** 列出全部等待处理的预约摘要。 */
    List<String> listWaitingSummary();

    /** 按图书 ID 筛选等待处理的预约摘要。 */
    List<String> listWaitingSummary(Integer bookId);

    /** 馆员分配预约，把预约状态改为已处理。 */
    boolean allocate(long reservationId, String librarianId);

    /** 根据配置创建 JDBC 或内存版仓库。 */
    static ReservationRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcReservationRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryReservationRepository();
    }
}
