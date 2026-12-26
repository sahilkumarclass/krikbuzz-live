package com.sahilkumar.krikbuzz.team;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "teams")
@Getter
@NoArgsConstructor
public class Team {
    @Id
    private String id;
    private String name;
    private String shortName;
    private String logoUrl;
    private Instant createdAt;
}
