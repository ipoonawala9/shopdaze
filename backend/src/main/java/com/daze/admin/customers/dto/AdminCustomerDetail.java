package com.daze.admin.customers.dto;

import com.daze.admin.orders.dto.AdminOrderRow;
import com.daze.user.dto.AddressDto;
import java.util.List;

public record AdminCustomerDetail(AdminCustomerProfile profile, List<AddressDto> addresses, List<AdminOrderRow> orders) {}
