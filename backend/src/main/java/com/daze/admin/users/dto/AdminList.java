package com.daze.admin.users.dto;

import java.util.List;

public record AdminList(List<AdminAccount> admins, List<PendingInvite> invites) {}
