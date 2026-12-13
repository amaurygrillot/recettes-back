package ilenreste.unpeu.recettesback.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code /actuator/health} is what the deployment polls after starting a new image (docs/deployment-images.md). It has to
 * answer an anonymous caller, through the real filter chain, and say nothing but up or down; and it must stay the only
 * actuator endpoint: {@code env}, {@code beans} or {@code heapdump} would hand out configuration and secrets.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class ActuatorHealthTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void healthAnswersAnAnonymousCallerWithTheStatusOnly() {
        ResponseEntity<String> response = restTemplate.getForEntity("/actuator/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo("{\"status\":\"UP\"}");
    }

    @Test
    void noOtherActuatorEndpointIsServed() {
        for (String endpoint : new String[] {"/actuator", "/actuator/env", "/actuator/beans", "/actuator/heapdump",
                "/actuator/health/db"}) {
            assertThat(restTemplate.getForEntity(endpoint, String.class).getStatusCode())
                    .as(endpoint)
                    .isIn(HttpStatus.UNAUTHORIZED, HttpStatus.NOT_FOUND);
        }
    }
}
