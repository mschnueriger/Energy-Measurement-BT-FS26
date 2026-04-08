package petclinic;

import io.gatling.javaapi.core.*;
import io.gatling.javaapi.http.*;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

public class PetclinicSimulation extends Simulation {

	// Load VU count from system property (default = 1)
	private static final int vu = Integer.getInteger("vu", 1);

	// Base HTTP configuration
	private static final HttpProtocolBuilder httpProtocol = http
		.baseUrl("http://localhost:8080")
		.acceptHeader("text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
		.userAgentHeader("Mozilla/5.0");

	// Scenario definition
	private static final ScenarioBuilder scenario = scenario("Petclinic Navigation")
		.exec(
			http("Open Start Page")
				.get("/")
		)
		.pause(1)
		.exec(
			http("Open Find Owners Page")
				.get("/owners/find")
		)
		.pause(1)
		.exec(
			http("Search Specific Owner")
				.get("/owners/find")
				.queryParam("lastName", "Muster")
		);

	// Assertions
	private static final Assertion assertion =
		global().failedRequests().count().lt(1L);

	{
		setUp(
			scenario.injectOpen(atOnceUsers(vu))
		)
			.protocols(httpProtocol)
			.assertions(assertion);
	}
}
