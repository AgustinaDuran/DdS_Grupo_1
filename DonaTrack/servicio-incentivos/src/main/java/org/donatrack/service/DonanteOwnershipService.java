package org.donatrack.service;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
public class DonanteOwnershipService {

    private static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");

    private final DonanteIdentityClient donanteIdentityClient;

    public DonanteOwnershipService(DonanteIdentityClient donanteIdentityClient) {
        this.donanteIdentityClient = donanteIdentityClient;
    }

    public boolean puedeConsultar(Long donanteId, JwtAuthenticationToken autenticacion) {
        if (autenticacion == null || donanteId == null) {
            return false;
        }
        if (autenticacion.getAuthorities().contains(ADMIN)) {
            return true;
        }

        Long idAutenticado = donanteIdentityClient.buscarIdPorIdentidad(
                autenticacion.getToken().getSubject(), autenticacion.getToken().getTokenValue());
        return donanteId.equals(idAutenticado);
    }
}
