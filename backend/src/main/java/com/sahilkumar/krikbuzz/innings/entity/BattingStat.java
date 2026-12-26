package com.sahilkumar.krikbuzz.innings.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "batting_stats")
@Getter
@Setter
@NoArgsConstructor
public class BattingStat {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long inningsId;
    private String playerId;
    private int battingPosition;
    private int runs;
    private int ballsFaced;
    private int fours;
    private int sixes;
    private boolean isOut;
    private String dismissalType;
    private String dismissedBy;

    public BattingStat(Long inningsId, String playerId) {
        this.inningsId = inningsId;
        this.playerId = playerId;
    }
}
