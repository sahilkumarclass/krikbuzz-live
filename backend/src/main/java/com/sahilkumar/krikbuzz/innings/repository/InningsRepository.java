package com.sahilkumar.krikbuzz.innings.repository;

import com.sahilkumar.krikbuzz.innings.entity.Innings;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InningsRepository extends JpaRepository<Innings, Long> {

    Optional<Innings> findByCycleIdAndInningsNumber(Long cycleId, int inningsNumber);

    List<Innings> findByCycleIdInOrderByInningsNumber(Collection<Long> cycleIds);
}
