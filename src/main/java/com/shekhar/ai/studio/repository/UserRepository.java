package com.shekhar.ai.studio.repository;

import com.shekhar.ai.studio.dto.UserWorkspaceSummaryDto;
import com.shekhar.ai.studio.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);

    Boolean existsByUsername(String username);
    Boolean existsByEmail(String email);

    @Query("""
            select new com.shekhar.ai.studio.dto.UserWorkspaceSummaryDto(
                u.id,
                u.username,
                (select count(c) from Conversation c where c.user.id = u.id),
                (select count(d) from DocumentMetadata d where d.user.id = u.id)
            )
            from User u
            order by u.username
            """)
    List<UserWorkspaceSummaryDto> findWorkspaceActivity();
}
