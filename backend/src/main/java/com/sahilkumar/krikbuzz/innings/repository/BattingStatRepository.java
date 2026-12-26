package com.sahilkumar.krikbuzz.innings.repository;

import com.sahilkumar.krikbuzz.innings.entity.BattingStat;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BattingStatRepository extends JpaRepository<BattingStat, Long> {

    List<BattingStat> findByInningsIdInOrderById(Collection<Long> inningsIds);
}
