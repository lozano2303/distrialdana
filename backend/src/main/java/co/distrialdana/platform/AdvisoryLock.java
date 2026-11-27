package co.distrialdana.platform;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Un candado de PostgreSQL (pg_try_advisory_lock) para las tareas del worker: si hay dos workers, solo uno hace cada
 * tarea. El candado vive en su propia conexión mientras dura la tarea; la tarea usa otras.
 */
@Component
public class AdvisoryLock {

	private final JdbcTemplate jdbc;

	AdvisoryLock(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** Corre {@code task} si nadie tiene el candado {@code key}; si alguien lo tiene, devuelve vacío sin esperar. */
	public <T> Optional<T> runExclusively(long key, Supplier<T> task) {
		return jdbc.execute((ConnectionCallback<Optional<T>>) connection -> {
			if (!call(connection, "select pg_try_advisory_lock(?)", key)) {
				return Optional.empty();
			}
			try {
				return Optional.ofNullable(task.get());
			}
			finally {
				call(connection, "select pg_advisory_unlock(?)", key);
			}
		});
	}

	private static boolean call(Connection connection, String sql, long key) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setLong(1, key);
			try (ResultSet rs = statement.executeQuery()) {
				return rs.next() && rs.getBoolean(1);
			}
		}
	}

}
