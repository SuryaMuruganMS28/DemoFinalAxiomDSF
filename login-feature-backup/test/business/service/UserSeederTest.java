package com.example.studentapi.business.service;

import com.example.studentapi.persistence.entity.User;
import com.example.studentapi.persistence.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserSeederTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserSeeder userSeeder;

    @Test
    void run_emptyRepo_seedsAdminUser() throws Exception {
        when(userRepository.count()).thenReturn(0L);
        when(passwordEncoder.encode("admin123")).thenReturn("$2a$10$encodedHash");

        userSeeder.run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertEquals("admin", saved.getUsername());
        assertEquals("$2a$10$encodedHash", saved.getPassword());
        assertTrue(saved.isEnabled());
    }

    @Test
    void run_existingUsers_skips() throws Exception {
        when(userRepository.count()).thenReturn(1L);

        userSeeder.run();

        verify(userRepository, never()).save(any(User.class));
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void run_seededPassword_isBCryptEncoded() throws Exception {
        when(userRepository.count()).thenReturn(0L);
        when(passwordEncoder.encode("admin123")).thenReturn("$2a$10$bcryptHash");

        userSeeder.run();

        verify(passwordEncoder).encode("admin123");
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertTrue(captor.getValue().getPassword().startsWith("$2a$10$"));
    }
}
