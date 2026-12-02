package com.daze.admin.content;

import com.daze.admin.auth.StepUp;
import com.daze.admin.catalog.ProductImageService;
import com.daze.admin.catalog.dto.MediaTicketRequest;
import com.daze.admin.content.dto.AdminBusiness;
import com.daze.admin.content.dto.AdminCategory;
import com.daze.admin.content.dto.AdminHome;
import com.daze.admin.content.dto.AdminSettings;
import com.daze.admin.content.dto.AdminShipping;
import com.daze.admin.content.dto.BusinessForm;
import com.daze.admin.content.dto.CategoryForm;
import com.daze.admin.content.dto.ContentEdit;
import com.daze.admin.content.dto.ContentRow;
import com.daze.admin.content.dto.HomeForm;
import com.daze.admin.content.dto.ShippingForm;
import com.daze.admin.content.dto.SiteUploadVerify;
import com.daze.common.BadRequestException;
import com.daze.content.SiteContentDto;
import com.daze.media.MediaService;
import com.daze.media.UploadTicket;
import com.daze.media.VerifiedMedia;
import com.daze.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
class ContentAdminController {

    private final ContentAdminService service;
    private final MediaService media;
    private final StepUp stepUp;

    ContentAdminController(ContentAdminService service, MediaService media, StepUp stepUp) {
        this.service = service;
        this.media = media;
        this.stepUp = stepUp;
    }

    @GetMapping("/content")
    List<ContentRow> pages() {
        return service.pages();
    }

    @GetMapping("/content/{key}")
    SiteContentDto page(@PathVariable String key) {
        return service.page(key);
    }

    @PutMapping("/content/{key}")
    SiteContentDto savePage(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String key, @RequestBody ContentEdit edit) {
        return service.savePage(me.id(), key, edit);
    }

    @GetMapping("/home")
    AdminHome home() {
        return service.home();
    }

    @PutMapping("/home")
    AdminHome saveHome(@AuthenticationPrincipal AuthenticatedUser me, @RequestBody HomeForm home) {
        return service.saveHome(me.id(), home);
    }

    @PostMapping("/uploads/site-image")
    UploadTicket siteTicket(@RequestBody(required = false) MediaTicketRequest body) {
        return media.ticket(MediaService.SITE_FOLDER, ProductImageService.kind(body == null ? null : body.kind()));
    }

    @PostMapping("/uploads/verify")
    VerifiedMedia verify(@RequestBody SiteUploadVerify body) {
        if (!"site".equals(body.folder())) {
            throw new BadRequestException("uploads here go to the site folder");
        }
        return media.verify(body.image(), MediaService.SITE_FOLDER, ProductImageService.kind(body.kind()));
    }

    @GetMapping("/categories")
    List<AdminCategory> categories() {
        return service.categories();
    }

    @PutMapping("/categories/{id}")
    AdminCategory saveCategory(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody CategoryForm form) {
        return service.saveCategory(me.id(), id, form);
    }

    @GetMapping("/settings")
    AdminSettings settings() {
        return service.settings();
    }

    @PutMapping("/settings/shipping")
    AdminShipping saveShipping(@AuthenticationPrincipal AuthenticatedUser me, HttpServletRequest request,
            @RequestBody ShippingForm form) {
        stepUp.require(request.getSession(false));
        return service.saveShipping(me.id(), form);
    }

    @PutMapping("/settings/business")
    AdminBusiness saveBusiness(@AuthenticationPrincipal AuthenticatedUser me, HttpServletRequest request,
            @RequestBody BusinessForm form) {
        stepUp.require(request.getSession(false));
        return service.saveBusiness(me.id(), form);
    }
}
