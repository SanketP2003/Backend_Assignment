package com.backend.project_proto.repository;

import com.backend.project_proto.model.MachineEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface EventRepository extends JpaRepository<MachineEvent, String> {

    @Query("SELECT COUNT(e), SUM(CASE WHEN e.defectCount = -1 THEN 0 ELSE e.defectCount END) " +
            "FROM MachineEvent e " +
            "WHERE e.machineId = :machineId AND e.eventTime >= :start AND e.eventTime < :end")
    Object[] getAggregatedStats(@Param("machineId") String machineId,
                                @Param("start") LocalDateTime start,
                                @Param("end") LocalDateTime end);

    @Query("SELECT e.lineId, " +
            "SUM(CASE WHEN e.defectCount = -1 THEN 0 ELSE e.defectCount END) as totalDefects, " +
            "COUNT(e) as eventCount " +
            "FROM MachineEvent e " +
            "WHERE e.eventTime >= :from AND e.eventTime < :to " +
            "GROUP BY e.lineId " +
            "ORDER BY totalDefects DESC")
    List<Object[]> findTopDefectLines(@Param("from") LocalDateTime from,
                                      @Param("to") LocalDateTime to,
                                      Pageable pageable);
}