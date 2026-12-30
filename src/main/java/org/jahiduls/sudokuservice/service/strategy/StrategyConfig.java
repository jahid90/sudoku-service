package org.jahiduls.sudokuservice.service.strategy;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class StrategyConfig {

    @Bean
    @Primary
    public SolverStrategy bitmaskMrvStrategy() {
        return new BitmaskMrvStrategy();
    }

    @Bean
    public SolverStrategy bruteForceStrategy() {
        return new BruteForceStrategy();
    }

}
