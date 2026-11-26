package co.distrialdana.security.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthAccountRepository extends JpaRepository<OAuthAccount, Long> {

	Optional<OAuthAccount> findByProviderAndProviderUserId(OAuthProvider provider, String providerUserId);

	Optional<OAuthAccount> findByAppUserAndProvider(AppUser appUser, OAuthProvider provider);

}
