package com.sahilkumar.krikbuzz.ball.repository;

import com.sahilkumar.krikbuzz.ball.entity.Ball;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BallRepository extends JpaRepository<Ball, Long> {
}
