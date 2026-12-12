package bg.deck.common.config;

import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.nio.charset.StandardCharsets;

import static bg.deck.common.constant.Constants.MESSAGES_BASENAME;

/**
 * The words the server writes itself, one file per language:
 * {@code i18n/messages.properties} in Bulgarian, {@code messages_en.properties}
 * in English.
 *
 * <p>Bulgarian is the base file, and nothing falls back to the machine's own
 * locale: a language with no file, or a key one file lacks, comes out in
 * Bulgarian — never as the key, and never in whatever the server happens to run in.
 */
@Configuration
public class I18nConfig {

    @Bean
    public MessageSource messageSource() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename(MESSAGES_BASENAME);
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }
}
