package com.sahilkumar.krikbuzz.match.repository;

import com.sahilkumar.krikbuzz.match.entity.Match;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface MatchRepository extends JpaRepository<Match, String> {

    /** Taken by whoever bowls the next ball. Conflicts with {@link #lockShared}. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Match m where m.id = :id")
    Optional<Match> lockForDelivery(String id);

    /** Taken by prediction submissions: many can hold it together, but no ball can be bowled meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select m from Match m where m.id = :id")
    Optional<Match> lockShared(String id);

    @Query("select m.lastSeq from Match m where m.id = :id")
    Optional<Long> findLastSeq(String id);
}
