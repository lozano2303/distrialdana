package co.distrialdana.platform;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Las tareas programadas (purgas, vencimientos) solo corren en el proceso worker, nunca en la API ni el tiempo real. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
@EnableScheduling
class SchedulingConfiguration {

}
