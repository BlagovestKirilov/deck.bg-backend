package bg.deck.common.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Properties;

@RequiredArgsConstructor
@Configuration
@EnableConfigurationProperties({EmailProperties.class, EmailDeliveryProperties.class, GuestProperties.class})
public class Config {

    private final EmailProperties emailProperties;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JavaMailSender javaMailSender() {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost(emailProperties.host());
        mailSender.setPort(emailProperties.port());
        mailSender.setUsername(emailProperties.username());
        mailSender.setPassword(emailProperties.password());

        Properties props = mailSender.getJavaMailProperties();
        props.put(EmailProperties.SMTP_AUTH, true);
        props.put(EmailProperties.STARTTLS_ENABLE, true);

        return mailSender;
    }
}
