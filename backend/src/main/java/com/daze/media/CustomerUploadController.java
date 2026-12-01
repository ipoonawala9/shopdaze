package com.daze.media;

import com.daze.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Signed upload slots for signed-in customers; each customer can only upload into their own folder. */
@RestController
class CustomerUploadController {

    private final MediaService media;

    CustomerUploadController(MediaService media) {
        this.media = media;
    }

    @PostMapping("/api/account/uploads/exchange-photo")
    UploadTicket exchangePhoto(@AuthenticationPrincipal AuthenticatedUser me) {
        return media.ticket(MediaService.exchangeFolder(me.id()));
    }
}
