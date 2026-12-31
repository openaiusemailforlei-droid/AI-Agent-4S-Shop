package com.foursshop.agent.domain.skill;
import java.util.List;
/** Metadata-only capability description; full skill instructions are loaded only after selection. */
public record SkillDefinition(String id,String domain,String description,List<String> triggerTerms,List<String> toolNames) {}