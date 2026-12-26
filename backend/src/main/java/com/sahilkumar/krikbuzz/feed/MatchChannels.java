package com.sahilkumar.krikbuzz.feed;

import com.sahilkumar.krikbuzz.match.repository.MatchRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Chat and WebSocket admission use the same set of match IDs. */
public interface MatchChannels {
    Optional<Long> findLastSeq(String id);

    default boolean existsById(String id) {
        return findLastSeq(id).isPresent();
    }

    @Component
    @Profile("!simulator-test")
    @RequiredArgsConstructor
    class Provider implements MatchChannels {
        private final JdbcClient jdbc;

        @Override
        public Optional<Long> findLastSeq(String id) {
            // The score feed is snapshot based. Its sockets carry chat only.
            return jdbc.sql("select 0::bigint from match_channels where id = ? and source = 'cricketdata'")
                    .param(id).query(Long.class).optional();
        }
    }

    @Component
    @Profile("simulator-test")
    @RequiredArgsConstructor
    class Legacy implements MatchChannels {
        private final MatchRepository matches;

        @Override
        public Optional<Long> findLastSeq(String id) {
            return matches.findLastSeq(id);
        }
    }
}
