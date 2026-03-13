package com.example.studentapi.business.service;

import com.example.studentapi.persistence.entity.User;
import com.example.studentapi.persistence.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CustomUserDetailsService service;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = new User("admin", "$2a$10$hashedpassword", true);
        testUser.setId(1L);
    }

    @Test
    void loadUserByUsername_existingUser_returnsUserDetails() {
        when(userRepository.findByUsername("admin")).thenReturn(Optional.of(testUser));

        UserDetails details = service.loadUserByUsername("admin");

        assertEquals("admin", details.getUsername());
        assertEquals("$2a$10$hashedpassword", details.getPassword());
        assertTrue(details.isEnabled());
        assertTrue(details.isAccountNonExpired());
        assertTrue(details.isAccountNonLocked());
        assertTrue(details.isCredentialsNonExpired());
        assertTrue(details.getAuthorities().isEmpty());
        verify(userRepository).findByUsername("admin");
    }

    @Test
    void loadUserByUsername_notFound_throwsException() {
        when(userRepository.findByUsername("unknown")).thenReturn(Optional.empty());

        UsernameNotFoundException ex = assertThrows(
                UsernameNotFoundException.class,
                () -> service.loadUserByUsername("unknown")
        );
        assertTrue(ex.getMessage().contains("unknown"));
        verify(userRepository).findByUsername("unknown");
    }

    @Test
    void loadUserByUsername_disabledUser_reflectedInUserDetails() {
        User disabledUser = new User("disabled", "$2a$10$hash", false);
        when(userRepository.findByUsername("disabled")).thenReturn(Optional.of(disabledUser));

        UserDetails details = service.loadUserByUsername("disabled");

        assertFalse(details.isEnabled());
        assertEquals("disabled", details.getUsername());
    }
}
