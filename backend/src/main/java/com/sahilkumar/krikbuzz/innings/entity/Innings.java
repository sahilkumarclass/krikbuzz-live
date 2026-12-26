package com.sahilkumar.krikbuzz.innings.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "innings")
@Getter
@Setter
@NoArgsConstructor
public class Innings {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String matchId;
    private Long cycleId;
    private int inningsNumber;
    private String battingTeamId;
    private String bowlingTeamId;
    private int totalRuns;
    private int wickets;
    private int legalBalls;
    private int extras;
    private Integer target;
    private String strikerId;
    private String nonStrikerId;
    private String currentBowlerId;
    private int overDeliveries;
    private int overRuns;
    private int overWickets;
    @Enumerated(EnumType.STRING)
    private InningsStatus status;
    private Instant startedAt;
    private Instant completedAt;

    public boolean isCompleted() {
        return status == InningsStatus.COMPLETED;
    }
}
