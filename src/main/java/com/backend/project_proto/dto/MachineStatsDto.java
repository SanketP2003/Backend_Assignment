package com.backend.project_proto.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;

import java.time.LocalDateTime;

@Data
@Getter
@AllArgsConstructor
public class MachineStatsDto {

    private String machineId;
    private LocalDateTime start;
    private LocalDateTime end;
    private long eventsCount;
    private long defectsCount;
    private double avgDefectRate;
    private String status;

}
