package com.undefinedv2.rejuntebot.service.chat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.undefinedv2.rejuntebot.config.chat.ChatProperties;
import com.undefinedv2.rejuntebot.model.chat.ConversationTurn;

/**
 * Historial de cada conversación, en memoria. Se pierde al reiniciar; guarda como mucho
 * {@code chat.max-conversations} conversaciones (descarta la usada hace más tiempo) y los últimos
 * {@code chat.history-turns} mensajes de cada una.
 */
@Component
public class ConversationStore {

	private final int historyTurns;

	private final Map<UUID, List<ConversationTurn>> conversations;

	public ConversationStore(ChatProperties properties) {
		this.historyTurns = properties.historyTurns();
		int maxConversations = properties.maxConversations();
		this.conversations = new LinkedHashMap<>(16, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<UUID, List<ConversationTurn>> eldest) {
				return size() > maxConversations;
			}
		};
	}

	public synchronized List<ConversationTurn> history(UUID conversationId) {
		List<ConversationTurn> turns = conversations.get(conversationId);
		return turns == null ? List.of() : List.copyOf(turns);
	}

	public synchronized void append(UUID conversationId, ConversationTurn userTurn, ConversationTurn assistantTurn) {
		List<ConversationTurn> turns = conversations.computeIfAbsent(conversationId, id -> new ArrayList<>());
		turns.add(userTurn);
		turns.add(assistantTurn);
		while (turns.size() > historyTurns) {
			turns.removeFirst();
		}
	}

	public synchronized boolean delete(UUID conversationId) {
		return conversations.remove(conversationId) != null;
	}

}
