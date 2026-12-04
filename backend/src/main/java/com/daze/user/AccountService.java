package com.daze.user;

import com.daze.common.BadRequestException;
import com.daze.common.IndianPhone;
import com.daze.common.NotFoundException;
import com.daze.common.PhoneNumbers;
import com.daze.common.TextSanitizer;
import com.daze.common.TooManyRequestsException;
import com.daze.common.UnauthorizedException;
import com.daze.security.RateLimitPolicy;
import com.daze.security.RateLimiter;
import com.daze.security.SessionInvalidator;
import com.daze.user.dto.AddressDto;
import com.daze.user.dto.AddressRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profile, address book and account deletion. Every lookup is scoped to the signed-in user. */
@Service
public class AccountService {

    static final int MAX_ADDRESSES = 10;
    private static final RateLimitPolicy DELETE_ACCOUNT = new RateLimitPolicy("delete-account", 5, Duration.ofHours(1));

    private final UserRepository users;
    private final AddressRepository addresses;
    private final PasswordEncoder encoder;
    private final SessionInvalidator sessions;
    private final RateLimiter limiter;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final JdbcClient jdbc;

    public AccountService(UserRepository users, AddressRepository addresses, PasswordEncoder encoder,
            SessionInvalidator sessions, RateLimiter limiter, Clock clock, TransactionTemplate tx, JdbcClient jdbc) {
        this.users = users;
        this.addresses = addresses;
        this.encoder = encoder;
        this.sessions = sessions;
        this.limiter = limiter;
        this.clock = clock;
        this.tx = tx;
        this.jdbc = jdbc;
    }

    @Transactional
    public User updateProfile(UUID userId, String fullName, String phone) {
        User user = users.findById(userId).orElseThrow(UnauthorizedException::new);
        user.setFullName(TextSanitizer.cleanRequired(fullName, "name", 80));
        user.setPhone(PhoneNumbers.normalise(phone));
        return user;
    }

    @Transactional(readOnly = true)
    public List<AddressDto> addresses(UUID userId) {
        return addresses.findByUserIdOrderByIsDefaultDescCreatedAtAsc(userId).stream().map(AddressDto::of).toList();
    }

    @Transactional(readOnly = true)
    public AddressDto address(UUID userId, UUID id) {
        return AddressDto.of(owned(userId, id));
    }

    @Transactional
    public AddressDto createAddress(UUID userId, AddressRequest req) {
        if (addresses.countByUserId(userId) >= MAX_ADDRESSES) {
            throw new BadRequestException("you can save up to " + MAX_ADDRESSES + " addresses");
        }
        Address a = new Address(userId, clock.instant());
        apply(a, req);
        a = addresses.saveAndFlush(a);
        if (a.isDefault()) {
            addresses.clearOtherDefaults(userId, a.getId());
        }
        return AddressDto.of(a);
    }

    @Transactional
    public AddressDto updateAddress(UUID userId, UUID id, AddressRequest req) {
        Address a = owned(userId, id);
        apply(a, req);
        addresses.flush();
        if (a.isDefault()) {
            addresses.clearOtherDefaults(userId, a.getId());
        }
        return AddressDto.of(a);
    }

    @Transactional
    public void deleteAddress(UUID userId, UUID id) {
        addresses.delete(owned(userId, id));
    }

    /**
     * Anonymises the account and removes everything that identifies the person: addresses, pending
     * email links, their newsletter subscription and their browsing events. Order records (Plan 2) stay for tax purposes.
     * The password check runs before the transaction; the erase is one short write.
     */
    public void deleteAccount(UUID userId, String password) {
        if (!limiter.tryConsume(userId.toString(), DELETE_ACCOUNT)) {
            throw new TooManyRequestsException();
        }
        User user = users.findById(userId).orElseThrow(UnauthorizedException::new);
        if (!encoder.matches(password, user.getPasswordHash())) {
            throw new UnauthorizedException("incorrect password");
        }
        sessions.invalidateAll(userId);
        String formerEmail = user.getEmail();
        tx.executeWithoutResult(status -> {
            addresses.deleteAllForUser(userId);
            jdbc.sql("delete from auth_tokens where user_id = :id").param("id", userId).update();
            jdbc.sql("delete from events where user_id = :id").param("id", userId).update();
            jdbc.sql("delete from newsletter_subscribers where email = :email").param("email", formerEmail).update();
            jdbc.sql("""
                            update users set email = :email, full_name = 'Deleted user', phone = null,
                                   password_hash = '!deleted', status = 'DISABLED', deleted_at = :now
                            where id = :id""")
                    .param("email", "deleted-" + userId + "@deleted.invalid")
                    .param("now", java.sql.Timestamp.from(clock.instant()))
                    .param("id", userId)
                    .update();
        });
    }

    private Address owned(UUID userId, UUID id) {
        // Someone else's address looks exactly like one that doesn't exist.
        return addresses.findByIdAndUserId(id, userId).orElseThrow(NotFoundException::new);
    }

    private static void apply(Address a, AddressRequest req) {
        AddressDto n = normalise(req);
        a.update(n.name(), n.phone(), n.line1(), n.line2(), n.city(), n.state(), n.pincode(), n.isDefault());
    }

    /** Validates and cleans an address without saving it (id is null). Used by checkout for one-off addresses. */
    public static AddressDto normalise(AddressRequest req) {
        if (!IndianStates.isValid(req.state())) {
            throw new BadRequestException("choose a state from the list");
        }
        String phone = IndianPhone.normalise(req.phone());
        if (phone == null) {
            throw new BadRequestException("enter a valid 10-digit indian mobile number");
        }
        return new AddressDto(null, TextSanitizer.cleanRequired(req.name(), "name", 80), phone,
                TextSanitizer.cleanRequired(req.line1(), "address line 1", 120),
                TextSanitizer.cleanOptional(req.line2(), "address line 2", 120),
                TextSanitizer.cleanRequired(req.city(), "city", 60), req.state(), req.pincode(), req.defaultAddress());
    }
}
