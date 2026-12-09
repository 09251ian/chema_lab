package com.chemlab.model;

/** A logged-in account. The password hash never leaves the DAO. */
public record User(int id, String username, String fullName, Role role, boolean active,
                   String contactNumber, String idNumber) {

    public boolean isStaff() {
        return role.isStaff();
    }
}
