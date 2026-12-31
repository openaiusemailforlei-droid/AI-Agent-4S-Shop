package com.foursshop.agent.domain.skill;

import com.foursshop.agent.infrastructure.persistence.mapper.SkillMapper;
import com.foursshop.agent.infrastructure.persistence.record.SkillRow;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * In-memory Skill catalogue loaded from PostgreSQL at application startup.
 *
 * <p>The registry implements progressive disclosure: the Agent first selects
 * a concise Skill description, then later workflow stages can load only the
 * selected Skill's detailed instructions and authorized tools.</p>
 */
@Component
public class SkillRegistry {

    private final List<SkillDefinition> skills;

    /**
     * Loads enabled Skill metadata from the database.
     *
     * @param skillMapper MyBatis mapper that reads agent.skill_definition
     * @implNote Called by Spring dependency injection during application startup.
     *           Skill metadata is cached in memory; changing the catalogue requires
     *           an application refresh/restart until administrative reload is implemented.
     */
    public SkillRegistry(SkillMapper skillMapper) {
        this.skills = skillMapper.findEnabledSkills().stream()
                .map(this::toDefinition)
                .toList();
    }

    /**
     * Returns the current enabled Skill catalogue.
     *
     * @return immutable list of lightweight Skill definitions
     * @implNote Called by diagnostics, tests and future Skill administration endpoints.
     */
    public List<SkillDefinition> list() {
        return skills;
    }

    /**
     * Selects the most specific Skill whose trigger term appears in the user message.
     *
     * @param message raw user request text
     * @return best matching Skill, or empty when no trigger term matches
     * @implNote Called by the LangGraph4j understand node in
     *           {@code AgentOrchestrator}. Longest-match-first avoids a generic
     *           short term winning over a more specific business phrase.
     */
    public Optional<SkillDefinition> resolve(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }

        String normalizedMessage = message.toLowerCase();
        return skills.stream()
                .filter(skill -> skill.triggerTerms().stream()
                        .anyMatch(term -> normalizedMessage.contains(term.toLowerCase())))
                .max(Comparator.comparingInt(skill -> skill.triggerTerms().stream()
                        .filter(term -> normalizedMessage.contains(term.toLowerCase()))
                        .mapToInt(String::length)
                        .max()
                        .orElse(0)));
    }

    /**
     * Converts a database projection to the domain Skill model.
     *
     * @param row database record returned by SkillMapper
     * @return domain model with immutable trigger-term and tool lists
     * @implNote Called by the constructor while loading the Skill catalogue.
     */
    private SkillDefinition toDefinition(SkillRow row) {
        return new SkillDefinition(
                row.skillCode(),
                row.domain(),
                row.description(),
                splitPipeDelimited(row.triggerTermsPipeDelimited()),
                splitPipeDelimited(row.toolNamesPipeDelimited()),
                splitPipeDelimited(row.requiredFieldsPipeDelimited())
        );
    }

    /**
     * Splits a pipe-delimited database column into normalized non-empty values.
     *
     * @param value database column value; may be null or blank
     * @return immutable list of trimmed values
     * @implNote Called by {@code toDefinition} for trigger terms and tool names.
     */
    private List<String> splitPipeDelimited(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split("\\|"))
                .map(String::trim)
                .filter(term -> !term.isEmpty())
                .toList();
    }
}
