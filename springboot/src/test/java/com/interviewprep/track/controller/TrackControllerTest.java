package com.interviewprep.track.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewprep.track.service.TrackService;
import com.interviewprep.track.service.dto.TrackSummaryView;
import com.interviewprep.track.service.dto.TrackView;
import com.interviewprep.track.service.llm.TrackDecompositionException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TrackController.class)
class TrackControllerTest {

  @Autowired private MockMvc mockMvc;
  @MockitoBean private TrackService trackService;

  @Test
  void blankGoalReturns400() throws Exception {
    mockMvc
        .perform(
            post("/tracks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"goal\": \"\", \"level\": \"mid\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void oversizedGoalReturns400() throws Exception {
    String tooLong = "x".repeat(501);
    mockMvc
        .perform(
            post("/tracks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"goal\": \"" + tooLong + "\", \"level\": \"mid\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void invalidBudgetOnCreateReturns400() throws Exception {
    mockMvc
        .perform(
            post("/tracks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"goal\": \"prep me for SDE II\", \"level\": \"mid\", \"durationDays\": 0,"
                        + " \"hoursPerWeek\": 10}"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            post("/tracks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"goal\": \"prep me for SDE II\", \"level\": \"mid\", \"durationDays\": 28,"
                        + " \"hoursPerWeek\": 99}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void decomposerFailureReturns502() throws Exception {
    when(trackService.createTrack(anyString(), anyString(), any(), any()))
        .thenThrow(new TrackDecompositionException("boom"));

    mockMvc
        .perform(
            post("/tracks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"goal\": \"prep me for an SDE II role\", \"level\": \"mid\"}"))
        .andExpect(status().isBadGateway());
  }

  @Test
  void validRequestReturns201() throws Exception {
    when(trackService.createTrack(anyString(), anyString(), any(), any()))
        .thenReturn(
            new TrackView(
                1L,
                "prep me for an SDE II role",
                "mid",
                14,
                12,
                1440,
                1440,
                java.util.List.of(),
                false));

    mockMvc
        .perform(
            post("/tracks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"goal\": \"prep me for an SDE II role\", \"level\": \"mid\","
                        + " \"durationDays\": 14, \"hoursPerWeek\": 12}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.durationDays").value(14))
        .andExpect(jsonPath("$.targetMinutes").value(1440));
  }

  @Test
  void updateBudgetReturnsRescaledTrackAndValidatesInput() throws Exception {
    when(trackService.updateBudget(1L, 56, 15))
        .thenReturn(new TrackView(1L, "SDE II", "mid", 56, 15, 7200, 7200, List.of(), false));

    mockMvc
        .perform(
            patch("/tracks/1/budget")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"durationDays\": 56, \"hoursPerWeek\": 15}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.durationDays").value(56))
        .andExpect(jsonPath("$.hoursPerWeek").value(15))
        .andExpect(jsonPath("$.targetMinutes").value(7200));

    mockMvc
        .perform(
            patch("/tracks/1/budget")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"durationDays\": 400, \"hoursPerWeek\": 10}"))
        .andExpect(status().isBadRequest());

    when(trackService.updateBudget(anyLong(), anyInt(), anyInt()))
        .thenThrow(new NoSuchElementException("missing"));
    mockMvc
        .perform(
            patch("/tracks/999/budget")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"durationDays\": 28, \"hoursPerWeek\": 10}"))
        .andExpect(status().isNotFound());
  }

  @Test
  void listTracksReturnsSummaries() throws Exception {
    when(trackService.listTracks())
        .thenReturn(
            List.of(
                new TrackSummaryView(
                    7L,
                    "prep me for an SDE II role",
                    "mid",
                    28,
                    10,
                    2400,
                    OffsetDateTime.parse("2026-10-13T10:00:00Z"))));

    mockMvc
        .perform(get("/tracks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(7))
        .andExpect(jsonPath("$[0].level").value("mid"))
        .andExpect(jsonPath("$[0].targetMinutes").value(2400));
  }
}
