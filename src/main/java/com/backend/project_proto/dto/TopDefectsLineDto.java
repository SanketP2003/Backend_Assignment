package com.backend.project_proto.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;

@Data
@Getter
@AllArgsConstructor
public class TopDefectsLineDto {

    private String lineId;
    private long totalDefects;
    private long eventCount;
    private double defectsPercent;

}
