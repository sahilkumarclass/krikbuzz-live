package com.sahilkumar.krikbuzz.ai.commentary;

import com.sahilkumar.krikbuzz.event.EventType;
import com.sahilkumar.krikbuzz.event.JobQueue;
import com.sahilkumar.krikbuzz.event.JobQueue.Job;
import com.sahilkumar.krikbuzz.event.OutboxService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class CommentaryStore {

    private final JdbcClient jdbc;
    private final OutboxService outbox;
    private final JobQueue jobs;

    public List<CommentaryFacts> facts(String matchId, List<Long> seqs) {
        return jdbc.sql("""
                select b.seq as id, s.name as batsman, w.name as bowler, b.bat_runs, b.extra_runs, b.extra_type,
                       b.is_legal, b.is_wicket, b.wicket_type
                from balls b join players s on s.id = b.batsman_id join players w on w.id = b.bowler_id
                where b.match_id = :match and b.seq in (:seqs) order by b.seq""")
                .param("match", matchId).param("seqs", seqs)
                .query((r, n) -> new CommentaryFacts(r.getLong("id"), r.getString("batsman"), r.getString("bowler"),
                        r.getInt("bat_runs"), r.getInt("extra_runs"), r.getString("extra_type"),
                        r.getBoolean("is_legal"), r.getBoolean("is_wicket"), r.getString("wicket_type")))
                .list();
    }

    /** Only the first successful write counts, so a job that runs twice changes nothing and broadcasts nothing. */
    @Transactional
    public void save(Job job, String text) {
        int updated = jdbc.sql("""
                update balls set commentary = ?, commentary_status = 'GENERATED'
                where match_id = ? and seq = ? and commentary_status <> 'GENERATED'""")
                .params(text, job.matchId(), job.ballSeq()).update();
        if (updated == 1) {
            outbox.enqueue(job.matchId(), EventType.COMMENTARY, job.matchId() + ":" + job.ballSeq(),
                    OutboxService.body(EventType.COMMENTARY, job.matchId(), "ballSeq", job.ballSeq(), "text", text,
                            "source", "AI"));
        }
        jobs.finish(job.id(), true);
    }

    @Transactional
    public void giveUp(Job job) {
        jdbc.sql("update balls set commentary_status = 'FAILED' where match_id = ? and seq = ? and commentary_status = 'PENDING'")
                .params(job.matchId(), job.ballSeq()).update();
        jobs.finish(job.id(), false);
    }
}
