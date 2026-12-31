package com.foursshop.agent.domain.skill;

import java.util.List;

/**
 * Lightweight domain representation of a business capability.
 *
 * @param id stable Skill code stored in PostgreSQL
 * @param domain business domain, such as SALES or AFTER_SALES
 * @param description short description exposed during planning
 * @param triggerTerms keywords used by the first-stage deterministic matcher
 * @param toolNames identifiers of tools considered after authorization
 * @param requiredFields fields that must be present before the workflow executes
 */
public record SkillDefinition(
        String id,
        String domain,
        String description,
        List<String> triggerTerms,
        List<String> toolNames,
        List<String> requiredFields
) {
}
