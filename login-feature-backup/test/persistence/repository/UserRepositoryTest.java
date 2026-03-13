package com.example.studentapi.persistence.repository;

import com.example.studentapi.persistence.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void saveAndFindByUsername_roundTrip() {
        User user = new User("testuser", "hashedpass", true);
        userRepository.save(user);

        Optional<User> found = userRepository.findByUsername("testuser");
        assertTrue(found.isPresent());
        assertEquals("testuser", found.get().getUsername());
        assertEquals("hashedpass", found.get().getPassword());
        assertTrue(found.get().isEnabled());
        assertNotNull(found.get().getId());
    }

    @Test
    void entityAnnotations_correct() {
        assertTrue(User.class.isAnnotationPresent(Entity.class));

        Table table = User.class.getAnnotation(Table.class);
        assertNotNull(table);
        assertEquals("app_users", table.name());

        try {
            var idField = User.class.getDeclaredField("id");
            assertTrue(idField.isAnnotationPresent(Id.class));
            assertTrue(idField.isAnnotationPresent(GeneratedValue.class));
            assertEquals(GenerationType.IDENTITY, idField.getAnnotation(GeneratedValue.class).strategy());
            assertEquals("integer", idField.getAnnotation(Column.class).columnDefinition());
        } catch (NoSuchFieldException e) {
            fail("Field 'id' not found on User entity");
        }
    }

    @Test
    void findByUsername_notFound_returnsEmpty() {
        Optional<User> found = userRepository.findByUsername("nonexistent");
        assertTrue(found.isEmpty());
    }

    @Test
    void save_duplicateUsername_throwsException() {
        User user1 = new User("dupuser", "pass1", true);
        userRepository.save(user1);
        userRepository.flush();

        User user2 = new User("dupuser", "pass2", true);
        assertThrows(Exception.class, () -> {
            userRepository.save(user2);
            userRepository.flush();
        });
    }

    @Test
    void save_enabledDefaultsToTrue() {
        User user = new User();
        assertTrue(user.isEnabled());
    }
}
