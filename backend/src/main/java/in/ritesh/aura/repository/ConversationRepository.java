package in.ritesh.aura.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import in.ritesh.aura.entity.Conversation;

public interface ConversationRepository extends JpaRepository<Conversation, String> {
    List<Conversation> findAllByTrashedAtIsNullAndPurgedAtIsNullOrderByPinnedAtDescUpdatedAtDescIdAsc();
    List<Conversation> findAllByPurgedAtIsNullOrderByPinnedAtDescUpdatedAtDescIdAsc();
}
