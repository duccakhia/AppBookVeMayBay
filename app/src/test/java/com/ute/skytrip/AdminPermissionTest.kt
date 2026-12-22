package com.ute.skytrip

import com.ute.skytrip.data.AccountRole
import com.ute.skytrip.data.Permission
import com.ute.skytrip.data.PermissionChecker
import org.junit.Assert.*
import org.junit.Test

class AdminPermissionTest {
    @Test fun privilegedPermissionsAreRoleSpecific() {
        assertTrue(PermissionChecker.allows(AccountRole.SUPER_ADMIN, Permission.MANAGE_PRIVILEGED_ACCOUNTS))
        assertFalse(PermissionChecker.allows(AccountRole.ADMIN, Permission.MANAGE_PRIVILEGED_ACCOUNTS))
        assertTrue(PermissionChecker.allows(AccountRole.ADMIN, Permission.MANAGE_CATALOG))
        assertTrue(PermissionChecker.allows(AccountRole.STAFF, Permission.VIEW_BOOKINGS))
        assertFalse(PermissionChecker.allows(AccountRole.STAFF, Permission.MANAGE_USERS))
        assertFalse(PermissionChecker.allows(AccountRole.USER, Permission.VIEW_DASHBOARD))
    }
}
