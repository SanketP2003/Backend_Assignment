package com.backend.project_proto.controller;

import com.backend.project_proto.dto.BatchIngestResponse;
import com.backend.project_proto.dto.EventInputDto;
import com.backend.project_proto.dto.MachineStatsDto;
import com.backend.project_proto.service.EventService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/events") // Note: PDF asks for different base paths, handled below
public class EventController {

    @Autowired
    private EventService eventService;

    @PostMapping("/batch")
    public BatchIngestResponse ingestBatch(@RequestBody List<EventInputDto> events) {
        return eventService.processBatch(events);
    }
}
