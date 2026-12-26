package com.sahilkumar.krikbuzz.simulator;

import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.cricket.BallGenerator;
import com.sahilkumar.krikbuzz.cricket.DeliveryGenerator;
import java.util.random.RandomGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SimulatorConfig {

    /** Available in every role because the admin endpoint on API instances uses the same generator. */
    @Bean
    DeliveryGenerator deliveryGenerator(AppProperties props) {
        long seed = props.simulator().seed();
        // java.util.Random is thread-safe: an admin request and the scheduler can draw concurrently.
        RandomGenerator random = seed == 0 ? new java.util.Random() : new java.util.Random(seed);
        return new BallGenerator(random, props.simulator().weights());
    }
}
