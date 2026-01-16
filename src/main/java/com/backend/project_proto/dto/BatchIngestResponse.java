package com.backend.project_proto.dto;

import lombok.Data;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

@Data
@Getter
public class BatchIngestResponse {

    private int accepted = 0;
    private int deduped = 0;
    private int updated = 0;
    private int rejected = 0;
    private List<RejectionDetail> rejections = new ArrayList<>();

    public void incrementAccepted() { accepted++; }
    public void incrementDeduped() { deduped++; }
    public void incrementUpdated() { updated++; }
    public void addRejection(String eventId, String reason) {
        this.rejections.add(new RejectionDetail(eventId, reason));
        this.rejected++;
    }

    public static class RejectionDetail {
        public String eventId;
        public String reason;

        public RejectionDetail(String eventId, String reason) {
            this.eventId = eventId;
            this.reason = reason;
        }
    }
}
