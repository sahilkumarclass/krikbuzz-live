package com.sahilkumar.krikbuzz.match.entity;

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

/** One complete play-through of the looping match. */
@Entity
@Table(name = "match_cycles")
@Getter
@Setter
@NoArgsConstructor
public class MatchCycle {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String matchId;
    private int cycleNumber;
    @Enumerated(EnumType.STRING)
    private MatchStatus status;
    private String winnerTeamId;
    private String resultText;
    private Instant startedAt;
    private Instant completedAt;
}
