package com.pif.api.auth;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.pif.api.config.PifProperties;
import com.pif.api.crypto.PasswordHasher;
import com.pif.api.data.AuthRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;

class DemoAccountInitializerTest {

  @Test
  void doesNotCreateTheDemoAccountInProduction() {
    AuthRepository repo = mock(AuthRepository.class);
    DemoAccountInitializer initializer =
        new DemoAccountInitializer(repo, new PasswordHasher(), productionProperties());

    initializer.run(new DefaultApplicationArguments(new String[0]));

    verifyNoInteractions(repo);
  }

  private static PifProperties productionProperties() {
    MockEnvironment env = new MockEnvironment()
        .withProperty("APP_ENV", "production")
        .withProperty("JWT_ACCESS_SECRET", "j".repeat(40))
        .withProperty("AUTH_TOKEN_PEPPER", "p".repeat(40))
        .withProperty("AUTH_IP_HASH_PEPPER", "q".repeat(40))
        .withProperty("BANK_ADVICE_HMAC_KEY", "b".repeat(40))
        .withProperty("BANK_LEDGER_KEY", "l".repeat(40))
        .withProperty("MFA_ENCRYPTION_KEY", "00".repeat(32));
    return new PifProperties(env);
  }
}
