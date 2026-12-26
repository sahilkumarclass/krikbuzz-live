package com.sahilkumar.krikbuzz.player;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "players")
@Getter
@NoArgsConstructor
public class Player {

    public enum PlayingRole { BATTER, KEEPER, ALL_ROUNDER, BOWLER }

    @Id
    private String id;
    private String teamId;
    private String name;
    @Enumerated(EnumType.STRING)
    private PlayingRole playingRole;
    private String battingStyle;
    private String bowlingStyle;
    private int battingOrder;
    private Instant createdAt;

    public boolean canBowl() {
        return playingRole == PlayingRole.BOWLER || playingRole == PlayingRole.ALL_ROUNDER;
    }
}
