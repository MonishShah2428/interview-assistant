package com.interviewprep.node.repository;

import com.interviewprep.node.entity.Track;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrackRepository extends JpaRepository<Track, Long> {

  /** Backed by {@code track_user_idx}. */
  List<Track> findByUserIdOrderByCreatedAtDesc(Long userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "UPDATE Track t SET t.durationDays = :durationDays, t.hoursPerWeek = :hoursPerWeek"
          + " WHERE t.id = :trackId")
  int updateBudget(
      @Param("trackId") Long trackId,
      @Param("durationDays") int durationDays,
      @Param("hoursPerWeek") int hoursPerWeek);
}
