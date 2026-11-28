package com.daze.checkout;

import com.daze.cart.dto.CartView;
import com.daze.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** The bag has lines that can't be bought as they are; the client gets the bag back to show why. */
public class CartProblemException extends ApiException {

    public CartProblemException(CartView cart) {
        super(HttpStatus.CONFLICT, "some items in your bag need attention", Map.of("cart", cart));
    }
}
