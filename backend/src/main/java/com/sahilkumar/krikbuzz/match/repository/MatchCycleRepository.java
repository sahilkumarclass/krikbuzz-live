package com.sahilkumar.krikbuzz.match.repository;

import com.sahilkumar.krikbuzz.match.entity.MatchCycle;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchCycleRepository extends JpaRepository<MatchCycle, Long> {

    Optional<MatchCycle> findFirstByMatchIdOrderByCycleNumberDesc(String matchId);
}
