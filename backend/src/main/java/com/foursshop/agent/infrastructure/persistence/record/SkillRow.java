package com.foursshop.agent.infrastructure.persistence.record;

/**
 * Database projection for one enabled Skill catalogue entry.
 *
 * @param skillCode stable Skill identifier
 * @param domain business domain
 * @param description concise capability description
 * @param triggerTermsPipeDelimited trigger terms separated by a vertical bar
 * @param toolNamesPipeDelimited tool identifiers separated by a vertical bar
 * @param requiredFieldsPipeDelimited required context fields separated by a vertical bar
 */
public record SkillRow(
        String skillCode,
        String domain,
        String description,
        String triggerTermsPipeDelimited,
        String toolNamesPipeDelimited,
        String requiredFieldsPipeDelimited
) {
}
