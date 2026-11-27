package co.distrialdana.storage.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.ActiveProfiles;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;

/** En el worker, la limpieza queda programada cada noche; en la API no existe. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@ActiveProfiles("worker")
class FileCleanupJobTests {

	@Autowired
	private ApplicationContext context;

	@Test
	void theWorkerSchedulesTheNightlyCleanup() {
		assertThat(context.getBeansOfType(ScheduledTaskHolder.class).values())
			.flatExtracting(ScheduledTaskHolder::getScheduledTasks)
			.extracting(task -> task.getTask().toString())
			.anyMatch(name -> name.contains("FileCleanupJob.run"));
		context.getBean(FileCleanupJob.class).run();
	}

}
