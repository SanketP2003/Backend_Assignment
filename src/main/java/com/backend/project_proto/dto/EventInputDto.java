package com.backend.project_proto.dto;

import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Data
@Getter
@Setter
@NoArgsConstructor
public class EventInputDto {

    private String eventId;
    private LocalDateTime eventTime;
    private LocalDateTime receivedTime;
    private String machineId;
    private long durationMs;
    private int defectCount;

}
