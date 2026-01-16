package com.backend.project_proto.controller;

import com.backend.project_proto.dto.MachineStatsDto;
import com.backend.project_proto.dto.TopDefectsLineDto;
import com.backend.project_proto.service.EventService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController // Separate controller for root paths if needed, or adjust mapping above
class StatsController {

    @Autowired
    private EventService eventService;

    // Re-mapping for strict PDF compliance
    // GET /stats
    @GetMapping("/stats")
    public MachineStatsDto getStats(@RequestParam String machineId,
                                    @RequestParam LocalDateTime start,
                                    @RequestParam LocalDateTime end) {
        return eventService.getMachineStats(machineId, start, end);
    }

    @GetMapping("/stats/top-defect-lines")
    public List<TopDefectsLineDto> getTopDefectLines(
            @RequestParam(required = false) String factoryId,
            @RequestParam LocalDateTime from,
            @RequestParam LocalDateTime to,
            @RequestParam(defaultValue = "10") int limit) {
        return eventService.getTopDefectLines(factoryId, from, to, limit);
    }
}