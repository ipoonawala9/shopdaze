package com.daze.email;

import com.daze.common.NotFoundException;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** End-to-end tests only (profile "e2e"): reads the last captured email. Never active in production. */
@Profile("e2e")
@RestController
public class TestEmailController {

    private final EmailSender sender;

    public TestEmailController(EmailSender sender) {
        this.sender = sender;
    }

    @GetMapping("/api/test/emails/latest")
    EmailMessage latest(@RequestParam String to) {
        if (!(sender instanceof LoggingEmailSender logging)) {
            throw new NotFoundException();
        }
        return logging.latestTo(to).orElseThrow(NotFoundException::new);
    }
}
