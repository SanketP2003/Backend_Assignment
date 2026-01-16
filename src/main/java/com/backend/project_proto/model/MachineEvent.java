package com.backend.project_proto.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "machine_events")
public class MachineEvent {

    @Id
    @Column(name = "event_id", unique = true, nullable = false)
    private String eventId;

    @Column(name = "machine_id", nullable = false)
    private String machineId;

    @Column(name = "event_time")
    private LocalDateTime eventTime;

    @Column(name = "received_time")
    private LocalDateTime receivedTime;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "defect_count")
    private int defectCount;

    @Column(name = "line_id")
    private String lineId;

    public boolean hasSamePayload(MachineEvent other) {
        if (other == null) return false;
        return this.eventId.equals(other.eventId) &&
                this.machineId.equals(other.machineId) &&
                this.durationMs.equals(other.durationMs) &&
                this.defectCount == other.defectCount;
    }
}
