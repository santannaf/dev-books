package santannaf.dev.books.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Concorrência para o streaming SSE do chat: tarefas em virtual threads + scheduler de heartbeat. */
@Configuration
public class SseConfig {

    /** Cada stream roda numa virtual thread (leitura bloqueante barata; libera a thread do Tomcat). */
    @Bean
    public ExecutorService sseExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    /** Heartbeat (`: ping`) para manter a conexão viva durante recuperação/geração. */
    @Bean
    public ScheduledExecutorService sseHeartbeatScheduler() {
        return Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("sse-heartbeat-", 0).factory());
    }
}
