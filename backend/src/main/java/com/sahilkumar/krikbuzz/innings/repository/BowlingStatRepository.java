package com.sahilkumar.krikbuzz.innings.repository;

import com.sahilkumar.krikbuzz.innings.entity.BowlingStat;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BowlingStatRepository extends JpaRepository<BowlingStat, Long> {

    List<BowlingStat> findByInningsIdInOrderById(Collection<Long> inningsIds);
}
