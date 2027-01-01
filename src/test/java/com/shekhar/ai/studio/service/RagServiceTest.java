package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.dto.ChatRequestDto;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.repository.ConversationRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class RagServiceTest {

    @Test
    void refusesToReuseAnotherUsersConversation() {
        ConversationRepository repository = mock(ConversationRepository.class);
        RagService service = new RagService(null, null, null, null, repository, null);
        User user = User.builder().id(42L).build();
        ChatRequestDto request = ChatRequestDto.builder()
                .conversationId("another-users-conversation")
                .question("Question")
                .build();

        when(repository.findByIdAndUser(request.getConversationId(), user)).thenReturn(Optional.empty());
        when(repository.existsByIdAndUserNot(request.getConversationId(), user)).thenReturn(true);

        assertThrows(ResourceNotFoundException.class, () -> service.askQuestion(request, user, null));

        verify(repository).findByIdAndUser(request.getConversationId(), user);
        verify(repository).existsByIdAndUserNot(request.getConversationId(), user);
        verify(repository, never()).save(any());
    }
}
