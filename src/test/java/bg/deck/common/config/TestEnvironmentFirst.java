package bg.deck.common.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Makes the test {@code application.properties} beat the machine's environment
 * variables in every test that starts Spring.
 *
 * <p>Spring ranks an environment variable above a properties file, so on a
 * developer's machine {@code SANTASE_MAIL_*} named the real mail server and a
 * test that registered an account sent a real email to a made-up address, which
 * came back as a bounce. Placed just above the environment, these stand-ins win
 * over it while {@code @TestPropertySource} and system properties still win over them.
 */
public class TestEnvironmentFirst implements EnvironmentPostProcessor {

    private static final String FILE = "application.properties";
    private static final String NAME = "testStandInsOverEnvironment";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        ClassPathResource file = new ClassPathResource(FILE);
        if (!file.exists() || environment.getPropertySources().contains(NAME)) {
            return;
        }
        try {
            environment.getPropertySources().addBefore(
                    StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                    new ResourcePropertySource(NAME, file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
