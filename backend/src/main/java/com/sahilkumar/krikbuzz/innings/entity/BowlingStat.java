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
@Table(name = "bowling_stats")
@Getter
@Setter
@NoArgsConstructor
public class BowlingStat {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long inningsId;
    private String playerId;
    private int legalBalls;
    private int runsConceded;
    private int wickets;
    private int wides;
    private int noBalls;

    public BowlingStat(Long inningsId, String playerId) {
        this.inningsId = inningsId;
        this.playerId = playerId;
    }
}
