package co.distrialdana.platform.web;

import java.io.IOException;
import java.io.Writer;

import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ErrorReportValve;

/**
 * Lo que Tomcat rechaza antes de llegar a Spring (por ejemplo, un %2F en la ruta) sale como Problem Details y no con
 * la página de error en HTML de Tomcat (hallazgo F-08 de las pruebas de ruptura). Sin versión del servidor ni detalle
 * de la excepción. Los errores que pasan por Spring ya traen su cuerpo, y esta válvula no los toca.
 */
public class ProblemJsonErrorReportValve extends ErrorReportValve {

	@Override
	protected void report(Request request, Response response, Throwable throwable) {
		int status = response.getStatus();
		if (status < 400 || response.getContentWritten() > 0 || !response.setErrorReported()) {
			return;
		}
		boolean clientError = status < 500;
		String code = clientError ? "malformed_request" : "request_failed";
		String title = clientError ? "La petición está mal formada" : "No se pudo atender la petición";
		String detail = clientError ? "Revisa la dirección de la petición." : "Inténtalo de nuevo más tarde.";
		String json = "{\"type\":\"https://example.com/problems/" + code.replace('_', '-') + "\",\"title\":\"" + title
				+ "\",\"status\":" + status + ",\"detail\":\"" + detail + "\",\"code\":\"" + code + "\"}";
		try {
			response.setContentType("application/problem+json");
			response.setCharacterEncoding("UTF-8");
			Writer writer = response.getReporter();
			if (writer != null) {
				writer.write(json);
				response.finishResponse();
			}
		}
		catch (IOException | IllegalStateException ex) {
			// Si ya no se puede escribir, queda solo el estado
		}
	}

}
