package com.sahilkumar.krikbuzz.match.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "matches")
@Getter
@Setter
@NoArgsConstructor
public class Match {
    @Id
    private String id;
    @Column(name = "team_a_id")
    private String teamAId;
    @Column(name = "team_b_id")
    private String teamBId;
    @Enumerated(EnumType.STRING)
    private MatchStatus status;
    /** Id of the match_cycles row being played. */
    private Long currentCycle;
    private int currentInnings;
    private long lastSeq;
    private int maxOvers;
    private Instant nextDeliveryAt;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private long version;

    /** Only call while holding the match row lock; a rollback takes the number back with it. */
    public long allocateSeq() {
        return ++lastSeq;
    }
}
