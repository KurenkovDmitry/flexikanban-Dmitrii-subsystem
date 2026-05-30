package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Who;

import java.util.UUID;

final class TestUsers {

    private TestUsers() {
    }

    static AppUser userWithEmail(UUID id, String email) {
        AppUser user = new AppUser();
        user.setId(id);

        Who who = new Who();
        who.setId(id);
        who.setEmail(email);
        user.setWho(who);

        return user;
    }
}
