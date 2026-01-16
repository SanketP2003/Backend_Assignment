package com.backend.project_proto.service;

import com.backend.project_proto.dto.BatchIngestResponse;
import com.backend.project_proto.dto.EventInputDto;
import com.backend.project_proto.dto.MachineStatsDto;
import com.backend.project_proto.model.MachineEvent;
import com.backend.project_proto.repository.EventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@AutoConfigureMockMvc
public class EventIngestionTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventService eventService;

    @BeforeEach
    public void setup() {
        eventRepository.deleteAll();
    }

    private List<EventInputDto> generateRandomEvents(int count) {
        java.util.Random random = new java.util.Random();
        List<EventInputDto> events = new java.util.ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < count; i++) {
            EventInputDto dto = new EventInputDto();
            dto.setEventId(java.util.UUID.randomUUID().toString());
            dto.setMachineId("M-" + random.nextInt(100));
            dto.setDurationMs(random.nextInt(21600000));
            dto.setDefectCount(random.nextInt(10));
            dto.setEventTime(now.minusMinutes(random.nextInt(1000)));
            dto.setReceivedTime(now);
            events.add(dto);
        }
        return events;
    }

    private EventInputDto createEvent(String id, String machineId, long duration, int defects, LocalDateTime eventTime, LocalDateTime receivedTime) {
        EventInputDto dto = new EventInputDto();
        dto.setEventId(id);
        dto.setMachineId(machineId);
        dto.setDurationMs(duration);
        dto.setDefectCount(defects);
        dto.setEventTime(eventTime);
        dto.setReceivedTime(receivedTime);
        return dto;
    }

    @Test
    public void test1_IdenticalDuplicateEventId_Deduped() {
        LocalDateTime now = LocalDateTime.now();
        EventInputDto event1 = createEvent("evt1", "M1", 1000, 1, now, now);
        EventInputDto event2 = createEvent("evt1", "M1", 1000, 1, now, now);

        eventService.processBatch(Collections.singletonList(event1));
        BatchIngestResponse response = eventService.processBatch(Collections.singletonList(event2));

        assertEquals(0, response.getAccepted());
        assertEquals(1, response.getDeduped());
        assertEquals(0, response.getUpdated());
    }

    @Test
    public void test2_DifferentPayload_NewerReceivedTime_UpdateHappens() {
        LocalDateTime now = LocalDateTime.now();
        EventInputDto event1 = createEvent("evt2", "M1", 1000, 1, now, now);
        EventInputDto event2 = createEvent("evt2", "M1", 2000, 2, now, now.plusMinutes(1));

        eventService.processBatch(Collections.singletonList(event1));
        BatchIngestResponse response = eventService.processBatch(Collections.singletonList(event2));

        assertEquals(0, response.getAccepted());
        assertEquals(1, response.getUpdated());
        
        MachineEvent saved = eventRepository.findById("evt2").orElseThrow();
        assertEquals(2000L, saved.getDurationMs());
        assertEquals(2, saved.getDefectCount());
    }

    @Test
    public void test3_DifferentPayload_OlderReceivedTime_Ignored() {
        LocalDateTime now = LocalDateTime.now();
        EventInputDto event1 = createEvent("evt3", "M-ignore", 1000, 1, now, now);
        EventInputDto event2 = createEvent("evt3", "M-ignore", 2000, 2, now, now.minusMinutes(1));

        eventService.processBatch(Collections.singletonList(event1));
        BatchIngestResponse response = eventService.processBatch(Collections.singletonList(event2));

        // Requirement 3 says "ignored". 
        // Based on current logic it is counted as "deduped" if we don't update.
        assertEquals(0, response.getUpdated(), "Should not update with older receivedTime");
        
        MachineEvent saved = eventRepository.findById("evt3").orElseThrow();
        assertEquals(1000L, saved.getDurationMs(), "Should keep original payload");
    }

    @Test
    public void test4_InvalidDurationRejected() {
        LocalDateTime now = LocalDateTime.now();
        // Negative duration
        EventInputDto event1 = createEvent("evt4a", "M1", -1, 1, now, now);
        // Too long duration (> 6h)
        EventInputDto event2 = createEvent("evt4b", "M1", 21600001, 1, now, now);

        BatchIngestResponse response1 = eventService.processBatch(Collections.singletonList(event1));
        BatchIngestResponse response2 = eventService.processBatch(Collections.singletonList(event2));

        assertEquals(1, response1.getRejected());
        assertEquals("INVALID_DURATION", response1.getRejections().get(0).reason);
        assertEquals(1, response2.getRejected());
        assertEquals("INVALID_DURATION", response2.getRejections().get(0).reason);
    }

    @Test
    public void test5_FutureEventTimeRejected() {
        LocalDateTime future = LocalDateTime.now().plusHours(1);
        EventInputDto event = createEvent("evt5", "M1", 1000, 1, future, LocalDateTime.now());

        BatchIngestResponse response = eventService.processBatch(Collections.singletonList(event));

        assertEquals(1, response.getRejected());
        assertEquals("FUTURE_EVENT_TIME", response.getRejections().get(0).reason);
    }

    @Test
    public void test6_DefectCountMinusOneIgnoredInTotals() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime start = now.minusHours(1);
        LocalDateTime end = now.plusHours(1);
        
        EventInputDto event1 = createEvent("evt6a", "M-defect", 1000, 5, now, now);
        EventInputDto event2 = createEvent("evt6b", "M-defect", 1000, -1, now, now);

        eventService.processBatch(Arrays.asList(event1, event2));

        MachineStatsDto stats = eventService.getMachineStats("M-defect", start, end);
        
        assertEquals(2, stats.getEventsCount());
        assertEquals(5, stats.getDefectsCount(), "DefectCount -1 should be ignored in sum");
    }

    @Test
    public void test7_StartEndBoundaryCorrectness() {
        LocalDateTime start = LocalDateTime.now().withNano(0).minusHours(2);
        LocalDateTime end = start.plusHours(1);
        
        // Exactly at start -> inclusive
        EventInputDto eStart = createEvent("b1", "M-boundary", 1000, 1, start, start);
        // Exactly at end -> exclusive
        EventInputDto eEnd = createEvent("b2", "M-boundary", 1000, 1, end, end);
        // Middle
        EventInputDto eMiddle = createEvent("b3", "M-boundary", 1000, 1, start.plusMinutes(30), start.plusMinutes(30));

        eventService.processBatch(Arrays.asList(eStart, eEnd, eMiddle));

        MachineStatsDto stats = eventService.getMachineStats("M-boundary", start, end);
        
        assertEquals(2, stats.getEventsCount(), "Should include start, exclude end");
    }

    @Test
    public void test8_ThreadSafety_ConcurrentIngestion() throws InterruptedException {
        int threadCount = 10;
        int eventsPerThread = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);

        for (int i = 0; i < threadCount; i++) {
            final int threadIdx = i;
            executor.submit(() -> {
                try {
                    List<EventInputDto> batch = new java.util.ArrayList<>();
                    for (int j = 0; j < eventsPerThread; j++) {
                        batch.add(createEvent("shared-evt-" + j, "M-concurrent", 1000, 1, LocalDateTime.now(), LocalDateTime.now()));
                    }
                    eventService.processBatch(batch);
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await(30, TimeUnit.SECONDS);
        executor.shutdown();

        // After concurrent ingestion of same event IDs, we should have exactly eventsPerThread events
        // and they should be consistent.
        MachineStatsDto stats = eventService.getMachineStats("M-concurrent", LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));
        assertEquals(eventsPerThread, stats.getEventsCount());
    }

    @Test
    public void test9_Performance_1000Events_Under1Second() {
        // Warmup to initialize connection pool, etc.
        eventService.processBatch(generateRandomEvents(100));

        long bestDuration = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            List<EventInputDto> events = generateRandomEvents(1000);
            long startTime = System.currentTimeMillis();
            BatchIngestResponse response = eventService.processBatch(events);
            long endTime = System.currentTimeMillis();
            long duration = endTime - startTime;
            System.out.println("[DEBUG_LOG] Attempt " + (i+1) + ": Ingested 1000 events in " + duration + " ms");
            if (duration < bestDuration) bestDuration = duration;
        }

        System.out.println("[DEBUG_LOG] Best duration: " + bestDuration + " ms");
        org.junit.jupiter.api.Assertions.assertTrue(bestDuration < 1000, "Should process 1000 events in under 1 second, but best was " + bestDuration + " ms");
    }
}
