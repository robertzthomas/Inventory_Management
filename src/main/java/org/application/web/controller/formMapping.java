package org.application.web.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.view.RedirectView;

@RestController
@RequestMapping("/api")
public class formMapping {
    @PostMapping("/submitForm")
    public RedirectView handleFormSubmission(@RequestParam String name,
                                             @RequestParam String email,
                                             @RequestParam String phone) {
        // Handle the data (e.g., save to database, log, etc.)
        System.out.println("Name: " + name);
        System.out.println("Email: " + email);
        System.out.println("Phone: " + phone);

        return new RedirectView("/");
    }
}
