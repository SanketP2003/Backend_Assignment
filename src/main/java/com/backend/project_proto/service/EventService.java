package com.backend.project_proto.service;

import com.backend.project_proto.dto.*;
import com.backend.project_proto.model.MachineEvent;
import com.backend.project_proto.repository.EventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class EventService {

    @Autowired
    private EventRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Transactional
    public BatchIngestResponse processBatch(List<EventInputDto> inputs) {
        BatchIngestResponse response = new BatchIngestResponse();
        LocalDateTime currentTime = LocalDateTime.now();
        List<EventInputDto> validInputs = inputs.stream()
                .filter(input -> isValid(input, currentTime, response))
                .collect(Collectors.toList());

        if (validInputs.isEmpty()) return response;
        List<String> ids = validInputs.stream().map(EventInputDto::getEventId).collect(Collectors.toList());
        String selectSql = "SELECT event_id, machine_id, duration_ms, defect_count, received_time FROM machine_events WHERE event_id = ANY(?)";

        Map<String, ExistingData> existingDataMap = new HashMap<>(ids.size());
        jdbcTemplate.query(selectSql, ps -> {
            ps.setArray(1, ps.getConnection().createArrayOf("text", ids.toArray(new String[0])));
        }, rs -> {
            ExistingData d = new ExistingData(
                rs.getString(1),
                rs.getString(2),
                rs.getLong(3),
                rs.getInt(4),
                rs.getTimestamp(5).toLocalDateTime()
            );
            existingDataMap.put(d.eventId, d);
        });
        List<MachineEvent> toInsert = new ArrayList<>();
        List<MachineEvent> toUpdate = new ArrayList<>();
        for (EventInputDto input : validInputs) {
            ExistingData existing = existingDataMap.get(input.getEventId());
            String lineId = "Line-" + input.getMachineId().split("-")[0];
            if (existing == null) {
                MachineEvent incoming = mapToEntity(input);
                toInsert.add(incoming);
                response.incrementAccepted();
            } else {
                boolean samePayload = existing.machineId.equals(input.getMachineId()) &&
                                     existing.durationMs == input.getDurationMs() &&
                                     existing.defectCount == input.getDefectCount();
                if (samePayload) {
                    response.incrementDeduped();
                } else if (input.getReceivedTime().isAfter(existing.receivedTime)) {
                    MachineEvent incoming = mapToEntity(input);
                    toUpdate.add(incoming);
                    response.incrementUpdated();
                } else {
                    response.incrementDeduped();
                }
            }
        }

        if (!toInsert.isEmpty()) {
            jdbcTemplate.batchUpdate(
                "INSERT INTO machine_events (event_id, machine_id, event_time, received_time, duration_ms, defect_count, line_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        MachineEvent e = toInsert.get(i);
                        ps.setString(1, e.getEventId());
                        ps.setString(2, e.getMachineId());
                        ps.setTimestamp(3, Timestamp.valueOf(e.getEventTime()));
                        ps.setTimestamp(4, Timestamp.valueOf(e.getReceivedTime()));
                        ps.setLong(5, e.getDurationMs());
                        ps.setInt(6, e.getDefectCount());
                        ps.setString(7, e.getLineId());
                    }
                    @Override
                    public int getBatchSize() { return toInsert.size(); }
                }
            );
        }
        if (!toUpdate.isEmpty()) {
            jdbcTemplate.batchUpdate(
                "UPDATE machine_events SET machine_id = ?, event_time = ?, received_time = ?, duration_ms = ?, defect_count = ?, line_id = ? WHERE event_id = ?",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        MachineEvent e = toUpdate.get(i);
                        ps.setString(1, e.getMachineId());
                        ps.setTimestamp(2, Timestamp.valueOf(e.getEventTime()));
                        ps.setTimestamp(3, Timestamp.valueOf(e.getReceivedTime()));
                        ps.setLong(4, e.getDurationMs());
                        ps.setInt(5, e.getDefectCount());
                        ps.setString(6, e.getLineId());
                        ps.setString(7, e.getEventId());
                    }
                    @Override
                    public int getBatchSize() { return toUpdate.size(); }
                }
            );
        }
        return response;
    }

    private static class ExistingData {
        String eventId;
        String machineId;
        long durationMs;
        int defectCount;
        LocalDateTime receivedTime;
        ExistingData(String eventId, String machineId, long durationMs, int defectCount, LocalDateTime receivedTime) {
            this.eventId = eventId;
            this.machineId = machineId;
            this.durationMs = durationMs;
            this.defectCount = defectCount;
            this.receivedTime = receivedTime;
        }
    }
    public MachineStatsDto getMachineStats(String machineId, LocalDateTime start, LocalDateTime end) {
        Object statsResultRaw = repository.getAggregatedStats(machineId, start, end);
        Object[] statsResult;
        if (statsResultRaw instanceof Object[]) {
            Object[] arr = (Object[]) statsResultRaw;
            if (arr.length > 0 && arr[0] instanceof Object[]) {
                statsResult = (Object[]) arr[0];
            } else {
                statsResult = arr;
            }
        } else if (statsResultRaw instanceof List) {
            List<?> list = (List<?>) statsResultRaw;
            if (list.isEmpty()) {
                return new MachineStatsDto(machineId, start, end, 0, 0, 0.0, "Healthy");
            }
            Object first = list.get(0);
            if (first instanceof Object[]) {
                statsResult = (Object[]) first;
            } else {
                statsResult = list.toArray();
            }
        } else {
            throw new RuntimeException("Unexpected result type from repository: " + statsResultRaw.getClass());
        }

        if (statsResult.length < 2) {
             throw new RuntimeException("Expected at least 2 elements in statsResult, got " + statsResult.length + ". Type: " + statsResultRaw.getClass() + " Content: " + java.util.Arrays.toString(statsResult));
        }
        long eventCount = ((Number) statsResult[0]).longValue();
        long defectCount = statsResult[1] != null ? ((Number) statsResult[1]).longValue() : 0;
        double hours = Math.max(Duration.between(start, end).toSeconds() / 3600.0, 1.0);
        double defectRate = defectCount / hours;
        String status = defectRate < 2.0 ? "Healthy" : "Warning";
        return new MachineStatsDto(machineId, start, end, eventCount, defectCount, defectRate, status);
    }

    public List<TopDefectsLineDto> getTopDefectLines(String factoryId, LocalDateTime from, LocalDateTime to, int limit) {
        return repository.findTopDefectLines(from, to, PageRequest.of(0, limit)).stream()
                .map(row -> new TopDefectsLineDto(
                        (String) row[0],
                        (long) row[1],
                        (long) row[2],
                        calculatePercentage((long) row[1], (long) row[2])
                ))
                .collect(Collectors.toList());
    }

    private double calculatePercentage(long defects, long events) {
        return events > 0 ? (double) defects / events * 100 : 0.0;
    }
    private boolean isValid(EventInputDto dto, LocalDateTime now, BatchIngestResponse response) {
        if (dto.getDurationMs() < 0 || dto.getDurationMs() > 21600000) {
            response.addRejection(dto.getEventId(), "INVALID_DURATION");
            return false;
        }
        if (dto.getEventTime().isAfter(now.plusMinutes(15))) {
            response.addRejection(dto.getEventId(), "FUTURE_EVENT_TIME");
            return false;
        }
        return true;
    }
    private MachineEvent mapToEntity(EventInputDto dto) {
        MachineEvent event = new MachineEvent();
        event.setEventId(dto.getEventId());
        event.setMachineId(dto.getMachineId());
        event.setEventTime(dto.getEventTime());
        event.setReceivedTime(dto.getReceivedTime());
        event.setDurationMs(dto.getDurationMs());
        event.setDefectCount(dto.getDefectCount());
        event.setLineId("Line-" + dto.getMachineId().split("-")[0]);
        return event;
    }
}