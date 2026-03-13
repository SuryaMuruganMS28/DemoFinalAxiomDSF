package com.example.studentapi.business.service;

import com.example.studentapi.persistence.entity.User;
import com.example.studentapi.persistence.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class UserSeeder implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(UserSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserSeeder(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) throws Exception {
        logger.info("Checking if default user seeding is needed...");
        long count = userRepository.count();
        if (count > 0) {
            logger.info("Users already exist (count={}). Skipping seed.", count);
            return;
        }
        logger.info("No users found. Seeding default admin user.");
        String encodedPassword = passwordEncoder.encode("admin123");
        User adminUser = new User("admin", encodedPassword, true);
        userRepository.save(adminUser);
        logger.info("Default admin user seeded successfully.");
    }
}
