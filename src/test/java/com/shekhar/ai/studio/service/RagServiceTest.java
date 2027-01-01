package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.dto.ChatRequestDto;
import com.shekhar.ai.studio.entity.Conversation;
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
        Conversation conversation = Conversation.builder()
                .id(request.getConversationId())
                .user(User.builder().id(7L).build())
                .build();

        when(repository.findById(request.getConversationId())).thenReturn(Optional.of(conversation));

        assertThrows(ResourceNotFoundException.class, () -> service.streamQuestionAnswer(request, user, null));

        verify(repository).findById(request.getConversationId());
        verify(repository, never()).findByIdAndUser(anyString(), any());
        verify(repository, never()).existsByIdAndUserNot(anyString(), any());
        verify(repository, never()).save(any());
    }
}
