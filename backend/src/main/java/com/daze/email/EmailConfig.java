package com.daze.email;

import com.daze.config.DazeProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

@Configuration
class EmailConfig {

    @Bean
    EmailSender emailSender(DazeProperties props, ObjectProvider<JavaMailSender> mail) {
        if ("smtp".equalsIgnoreCase(props.email().provider())) {
            JavaMailSender sender = mail.getIfAvailable();
            if (sender == null) {
                throw new IllegalStateException("daze.email.provider=smtp but spring.mail.host is not configured");
            }
            return new SmtpEmailSender(sender, props.email().from());
        }
        return new LoggingEmailSender();
    }
}
