package com.sahilkumar.krikbuzz.ball.entity;

import com.sahilkumar.krikbuzz.cricket.ExtraType;
import com.sahilkumar.krikbuzz.cricket.WicketType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "balls")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Ball {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String matchId;
    private Long cycleId;
    private Long inningsId;
    private long seq;
    private int overNumber;
    private int deliveryNumber;
    private Integer legalBallNumber;
    private String batsmanId;
    private String nonStrikerId;
    private String bowlerId;
    private int batRuns;
    private int extraRuns;
    @Enumerated(EnumType.STRING)
    private ExtraType extraType;
    private int totalRuns;
    private boolean isLegal;
    private boolean isWicket;
    @Enumerated(EnumType.STRING)
    private WicketType wicketType;
    private String dismissedPlayerId;
    private int scoreAfter;
    private int wicketsAfter;
    private int legalBallsAfter;
    private String nextStrikerId;
    private String nextNonStrikerId;
    private String nextBowlerId;
    private boolean inningsCompleted;
    private boolean matchCompleted;
    private String commentary;
    @Builder.Default
    private String commentaryStatus = "PENDING";
    private Instant createdAt;
}
