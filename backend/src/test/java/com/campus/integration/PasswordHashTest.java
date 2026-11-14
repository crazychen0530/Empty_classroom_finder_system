package com.campus.integration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.campus.util.PasswordHash;
class PasswordHashTest {
    @Test void hashesWithSaltAndSupportsLegacyMigration(){
        String a=PasswordHash.encode("test-password"),b=PasswordHash.encode("test-password");
        assertNotEquals(a,b);assertTrue(a.length()<=100);
        assertTrue(PasswordHash.matches("test-password",a));assertFalse(PasswordHash.matches("wrong",a));
        assertTrue(PasswordHash.matches("legacy","legacy"));assertFalse(PasswordHash.matches("wrong","legacy"));
    }
}
