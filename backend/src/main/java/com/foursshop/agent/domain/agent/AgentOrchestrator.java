package com.foursshop.agent.domain.agent;

import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.application.KnowledgeCitationContext;
import com.foursshop.agent.domain.skill.SkillDefinition;
import com.foursshop.agent.domain.skill.SkillRegistry;
import com.foursshop.agent.domain.tool.DealershipReadTools;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;

/**
 * Single-Agent LangGraph4j workflow for dealership pre-sales and after-sales tasks.
 *
 * <p>The graph uses explicit intent, parameter, clarification, authorization,
 * execution and result-validation stages. Business writes are not registered.</p>
 */
@Component
public class AgentOrchestrator {

    private static final Pattern VIN_PATTERN = Pattern.compile(
            "(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b|DEMO-VIN-[A-Z0-9]+");
    private static final Pattern PLATE_PATTERN = Pattern.compile(
            "[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-Z][A-Z0-9]{5}|DEMO-PLATE-[A-Z0-9-]+");
    private static final Pattern MODEL_YEAR_PATTERN = Pattern.compile(
            "(?i)[A-Z][A-Z0-9]+-20\\d{2}|[\\p{IsHan}]{2,8}.*20\\d{2}");
    private static final Pattern MILEAGE_PATTERN = Pattern.compile(
            "(?i)\\d{1,7}\\s*(公里|km|千公里)");
    private static final Pattern PHONE_PATTERN = Pattern.compile("1[3-9]\\d{9}");

    private final StateGraph<AgentState> graph;
    private final ChatClient chatClient;
    private final DealershipReadTools dealershipReadTools;

    /**
     * Builds the LangGraph4j graph and stores model, Skill, tool and security dependencies.
     *
     * @param chatClients optional Spring AI ChatClient provider
     * @param skillRegistry PostgreSQL-backed Skill catalogue
     * @param dealershipReadTools read-only dealership tools
     * @param userContext verified JWT principal accessor
     * @throws GraphStateException when the graph definition is invalid
     * @implNote Called by Spring dependency injection during application startup.
     */
    public AgentOrchestrator(
            ObjectProvider<ChatClient> chatClients,
            SkillRegistry skillRegistry,
            DealershipReadTools dealershipReadTools,
            AuthenticatedUserContext userContext
    ) throws GraphStateException {
        this.chatClient = chatClients.getIfAvailable();
        this.dealershipReadTools = dealershipReadTools;

        graph = new StateGraph<>(AgentState::new)
                .addNode("intent_recognition", (state, config) -> {
                    state.notifyProgress("INTENT_RECOGNITION", "正在识别业务意图和匹配服务能力");
                    SkillDefinition skill = skillRegistry.resolve(
                            state.text(AgentState.USER_MESSAGE)).orElse(null);

                    return CompletableFuture.completedFuture(Map.of(
                            AgentState.INTENT, skill == null ? "GENERAL" : skill.domain(),
                            AgentState.SKILL_ID, skill == null ? "general" : skill.id(),
                            AgentState.SKILL_DESCRIPTION, skill == null ? "一般咨询" : skill.description(),
                            AgentState.REQUIRED_FIELDS, skill == null
                                    ? "" : String.join("|", skill.requiredFields())
                    ));
                })
                .addNode("parameter_validation", (state, config) -> {
                    state.notifyProgress("PARAMETER_VALIDATION", "正在检查查询所需的车辆和业务信息");
                    List<String> missing = findMissingFields(
                            state.text(AgentState.REQUIRED_FIELDS),
                            state.text(AgentState.USER_MESSAGE));
                    return CompletableFuture.completedFuture(Map.of(
                            AgentState.MISSING_FIELDS, missing,
                            AgentState.NEEDS_USER_INPUT, !missing.isEmpty()
                    ));
                })
                .addNode("ask_user", (state, config) -> {
                    state.notifyProgress("ASK_USER", "正在确认是否还需要补充信息");
                    if (!Boolean.parseBoolean(state.text(AgentState.NEEDS_USER_INPUT))) {
                        return CompletableFuture.completedFuture(Map.of());
                    }
                    return CompletableFuture.completedFuture(Map.of(
                            AgentState.ANSWER, buildClarificationQuestion(
                                    state.stringList(AgentState.MISSING_FIELDS))
                    ));
                })
                .addNode("authorization", (state, config) -> {
                    state.notifyProgress("AUTHORIZATION", "正在校验当前用户的访问身份");
                    // The user identity and tenant are sourced from a verified JWT principal.
                    userContext.requireUser();
                    return CompletableFuture.completedFuture(Map.of(
                            AgentState.AUTHORIZATION_STATUS, "AUTHORIZED_READ_ONLY"
                    ));
                })
                .addNode("workflow_execution", (state, config) -> {
                    state.notifyProgress("WORKFLOW_EXECUTION", "正在执行查询或生成答复");
                    if (Boolean.parseBoolean(state.text(AgentState.NEEDS_USER_INPUT))) {
                        return CompletableFuture.completedFuture(Map.of());
                    }
                    return CompletableFuture.completedFuture(Map.of(
                            AgentState.ANSWER, composeAnswer(state)
                    ));
                })
                .addNode("result_validation", (state, config) -> {
                    state.notifyProgress("RESULT_VALIDATION", "正在检查答复内容和业务结果");
                    String answer = state.text(AgentState.ANSWER);
                    if (answer.isBlank()) {
                        answer = "当前无法生成可靠答复，请补充信息或稍后重试。";
                    }
                    return CompletableFuture.completedFuture(Map.of(
                            AgentState.ANSWER, answer,
                            AgentState.RESULT_VALIDATION, "PASSED",
                            AgentState.TASK_STATUS,
                            Boolean.parseBoolean(state.text(AgentState.NEEDS_USER_INPUT))
                                    ? "WAITING_USER_INPUT" : "COMPLETED"
                    ));
                })
                .addNode("completed", (state, config) -> {
                    state.notifyProgress("COMPLETED", "处理完成");
                    return CompletableFuture.completedFuture(Map.of("graphCompleted", true));
                })
                .addEdge(START, "intent_recognition")
                .addEdge("intent_recognition", "parameter_validation")
                .addEdge("parameter_validation", "ask_user")
                .addEdge("ask_user", "authorization")
                .addEdge("authorization", "workflow_execution")
                .addEdge("workflow_execution", "result_validation")
                .addEdge("result_validation", "completed")
                .addEdge("completed", END);
    }

    /**
     * Invokes the complete Agent workflow for one user message.
     *
     * @param request validated chat request
     * @param summary durable long-term conversation summary
     * @param recentHistory bounded recent conversation turns
     * @param progressListener request-scoped workflow progress callback
     * @return response with task status, answer and recognized intent
     * @throws IllegalStateException when graph execution fails
     * @implNote Called by ChatApplicationService.chat after the user message and task
     *           have been persisted. WAITING_USER_INPUT is returned when required
     *           business fields are missing.
     */
    public ChatResponse run(
            ChatRequest request,
            String summary,
            String recentHistory,
            AgentProgressListener progressListener
    ) {
        KnowledgeCitationContext.clear();
        String listenerId = UUID.randomUUID().toString();
        AgentProgressListenerRegistry.register(
                listenerId,
                progressListener == null ? AgentProgressListener.NO_OP : progressListener
        );
        try {
            AgentState state = graph.compile().invoke(Map.of(
                    AgentState.USER_MESSAGE, request.message(),
                    AgentState.SESSION_ID, request.sessionId(),
                    AgentState.SUMMARY, summary == null ? "" : summary,
                    AgentState.HISTORY, recentHistory == null ? "" : recentHistory,
                    AgentState.PROGRESS_LISTENER_ID, listenerId
            )).get();

            return new ChatResponse(
                    request.sessionId(),
                    UUID.randomUUID().toString(),
                    state.text(AgentState.TASK_STATUS),
                    state.text(AgentState.ANSWER),
                    state.text(AgentState.INTENT),
                    KnowledgeCitationContext.consume()
            );
        } catch (Exception exception) {
            KnowledgeCitationContext.clear();
            throw new IllegalStateException("Agent workflow execution failed", exception);
        } finally {
            AgentProgressListenerRegistry.remove(listenerId);
        }
    }

    /**
     * Determines which required fields are absent from the current user message.
     *
     * @param requiredFields pipe-delimited Skill field identifiers
     * @param message current user message
     * @return user-facing field labels that must be clarified
     * @implNote Called by the parameter_validation graph node.
     */
    private List<String> findMissingFields(String requiredFields, String message) {
        List<String> missing = new ArrayList<>();
        if (requiredFields.isBlank()) {
            return missing;
        }

        for (String field : requiredFields.split("\\|")) {
            boolean present = switch (field) {
                case "vin_or_plate" -> hasVinOrPlate(message);
                case "model_code" -> MODEL_YEAR_PATTERN.matcher(message).find();
                case "mileage_km" -> MILEAGE_PATTERN.matcher(message).find();
                case "preferred_time" -> hasPreferredTime(message);
                case "customer_identifier" -> PHONE_PATTERN.matcher(message).find()
                        || message.matches("(?is).*CUST-[A-Z0-9-]+.*");
                case "part_name_or_no" -> message.matches(
                        "(?is).*(机油|滤清器|刹车片|火花塞|蓄电池|DEMO-[A-Z0-9-]+).*");
                default -> true;
            };
            if (!present) {
                missing.add(field);
            }
        }
        return List.copyOf(missing);
    }

    /**
     * Checks whether the message contains a recognizable VIN or registration plate.
     *
     * @param message current user message
     * @return true when a VIN or plate pattern is present
     * @implNote Called by findMissingFields for vehicle-related Skills.
     */
    private boolean hasVinOrPlate(String message) {
        return VIN_PATTERN.matcher(message).find() || PLATE_PATTERN.matcher(message).find();
    }

    /**
     * Checks whether the message contains a concrete date or relative appointment time.
     *
     * @param message current user message
     * @return true when an appointment time expression is present
     * @implNote Called by findMissingFields for the test-drive Skill.
     */
    private boolean hasPreferredTime(String message) {
        return message.matches("(?is).*(今天|明天|后天|本周|下周|周[一二三四五六日天]|20\\d{2}[-年/]).*");
    }

    /**
     * Builds a concise clarification question from missing required fields.
     *
     * @param missingFields field identifiers returned by parameter validation
     * @return Chinese clarification question
     * @implNote Called by the ask_user graph node when the graph cannot safely execute.
     */
    private String buildClarificationQuestion(List<String> missingFields) {
        List<String> labels = missingFields.stream().map(field -> switch (field) {
            case "vin_or_plate" -> "车辆 VIN 或车牌号";
            case "model_code" -> "车型及年款";
            case "mileage_km" -> "当前行驶里程（公里）";
            case "preferred_time" -> "希望试驾的日期/时间";
            case "customer_identifier" -> "客户编号或登记手机号";
            case "part_name_or_no" -> "配件名称或配件编号";
            default -> field;
        }).toList();

        return "为了准确查询并避免使用错误车辆或业务信息，请您补充：" +
                String.join("、", labels) + "。";
    }

    /**
     * Generates a response with selected Skill context and read-only business tools.
     *
     * @param state graph state after intent, parameter and authorization checks
     * @return model answer or deterministic fallback when no model is configured
     * @implNote Called only by the workflow_execution graph node. Spring AI invokes
     *           selected @Tool methods and feeds their results back to the model.
     */
    private String composeAnswer(AgentState state) {
        if (chatClient == null) {
            try {
                return composeDeterministicReadAnswer(state);
            } catch (AccessDeniedException exception) {
                return "当前账号没有访问该业务数据的权限，请联系门店工作人员。";
            }
        }

        try {
            return chatClient.prompt()
                    .system("""
                            你是专业的汽车4S店售前售后服务助手。
                            只能依据用户输入、历史上下文和工具返回的真实数据回答。
                            你可以使用只读车辆、维修工单、配件库存、保养计划和企业知识库工具。
                            不得编造库存、价格、预约时段、维修结论或业务记录。
                            数据库库存数量只是查询时的记录，不代表已锁定或实时可售。
                            当前没有任何写操作工具；不得声称已创建预约、订单或修改业务数据。
                            如缺少关键标识，必须先向用户询问，不得自行猜测 VIN、车牌、车型年款或里程。
                            用中文回答，并区分数据库事实、知识库引用与一般性建议。
                            """)
                    .user("长期会话摘要：\n" + state.text(AgentState.SUMMARY)
                            + "\n近期对话：\n" + state.text(AgentState.HISTORY)
                            + "\n匹配技能：" + state.text(AgentState.SKILL_ID)
                            + "；技能说明：" + state.text(AgentState.SKILL_DESCRIPTION)
                            + "；业务分类：" + state.text(AgentState.INTENT)
                            + "\n客户当前问题：" + state.text(AgentState.USER_MESSAGE))
                    .tools(dealershipReadTools)
                    .call()
                    .content();
        } catch (RuntimeException exception) {
            return "智能服务暂时无法完成查询。已匹配能力：" + state.text(AgentState.SKILL_ID)
                    + "，请稍后重试或联系服务顾问。";
        }
    }

    /**
     * Executes supported read-only lookups without an LLM provider.
     *
     * @param state validated graph state containing the user message and selected Skill
     * @return answer based only on PostgreSQL or published knowledge retrieval results
     * @implNote Called by composeAnswer when no ChatClient is configured. This fallback
     *           deliberately supports only read-only operations and never creates or
     *           changes a business record.
     */
    private String composeDeterministicReadAnswer(AgentState state) {
        String message = state.text(AgentState.USER_MESSAGE);
        String skillId = state.text(AgentState.SKILL_ID);

        return switch (skillId) {
            case "vehicle-sales" -> {
                String keyword = extractVehicleModelKeyword(message);
                var models = dealershipReadTools.searchVehicleModels(keyword);
                if (models.isEmpty()) {
                    yield "当前门店车型目录中没有找到匹配车型。您可以提供品牌、车型名称或车身类型重新查询。";
                }
                yield models.stream().map(model ->
                        model.brand() + " " + model.modelName() + "（" + model.modelYear() + "）"
                                + "\n配置：" + model.trimName()
                                + "\n车型代码：" + model.modelCode()
                                + "\n车身类型：" + model.bodyStyle()
                                + "\n动力类型：" + model.fuelType()
                                + "\n座位数：" + model.seatingCapacity()
                                + "\n配置摘要：" + model.featureSummary()
                ).collect(java.util.stream.Collectors.joining("\n\n"));
            }
            case "vehicle-profile" -> {
                String identifier = extractVehicleIdentifier(message);
                if (identifier.isBlank()) {
                    yield "请提供车辆 VIN 或车牌号后，我才能查询车辆档案。";
                }
                var vehicles = dealershipReadTools.lookupVehicle(identifier);
                if (vehicles.isEmpty()) {
                    yield "未在当前门店数据库中找到匹配车辆：" + identifier;
                }
                yield vehicles.stream().map(vehicle ->
                        "车辆档案：\nVIN：" + vehicle.vin()
                                + "\n车牌：" + vehicle.plateNo()
                                + "\n品牌/车型：" + vehicle.brand() + " " + vehicle.model()
                                + "\n年款/配置：" + vehicle.modelYear() + " " + vehicle.trimName()
                                + "\n登记里程：" + vehicle.mileageKm() + " 公里"
                ).collect(java.util.stream.Collectors.joining("\n\n"));
            }
            case "repair" -> {
                String identifier = extractVehicleIdentifier(message);
                if (identifier.isBlank()) {
                    yield "请提供维修工单号、车辆 VIN 或车牌号后，我才能查询维修进度。";
                }
                var orders = dealershipReadTools.lookupRepairOrder(identifier);
                if (orders.isEmpty()) {
                    yield "未找到与 " + identifier + " 匹配的维修工单。";
                }
                yield orders.stream().map(order ->
                        "维修工单：" + order.orderNo()
                                + "\n车辆：" + order.model() + " / " + order.vin()
                                + "\n当前状态：" + order.status()
                                + "\n维修记录：" + order.diagnosis()
                                + "\n预估金额：" + (order.estimatedAmount() == null
                                ? "尚未提供" : order.estimatedAmount())
                ).collect(java.util.stream.Collectors.joining("\n\n"));
            }
            case "parts" -> {
                String keyword = extractPartKeyword(message);
                var parts = dealershipReadTools.searchParts(keyword);
                if (parts.isEmpty()) {
                    yield "未找到匹配配件。请提供更准确的配件名称或配件编号。";
                }
                yield parts.stream().map(part ->
                        "配件：" + part.partName()
                                + "\n配件编号：" + part.partNo()
                                + "\n品牌：" + part.brand()
                                + "\n数据库记录单价：" + part.unitPrice()
                                + "\n数据库记录库存：" + part.stockQty()
                                + "（该数量不是锁定库存）"
                ).collect(java.util.stream.Collectors.joining("\n\n"));
            }
            case "maintenance" -> {
                String modelCode = extractModelCode(message);
                Integer mileage = extractMileage(message);
                if (modelCode.isBlank() || mileage == null) {
                    yield "请提供车型代码（例如 CAMRY-2024）和当前里程（公里），我再查询适用的保养计划。";
                }
                var plans = dealershipReadTools.getMaintenancePlan(modelCode, mileage);
                if (plans.isEmpty()) {
                    yield "数据库中没有找到 " + modelCode + "、" + mileage
                            + " 公里对应的保养计划，请联系服务顾问确认。";
                }
                yield plans.stream().map(plan ->
                        plan.planName() + "\n适用车型：" + plan.modelCode()
                                + "\n适用里程：" + plan.mileageFromKm() + "-"
                                + plan.mileageToKm() + " 公里"
                                + "\n建议周期：" + plan.intervalMonths() + " 个月"
                                + "\n保养项目：" + plan.serviceItems()
                ).collect(java.util.stream.Collectors.joining("\n\n"));
            }
            case "knowledge" -> {
                var hits = dealershipReadTools.searchKnowledge(message, null);
                if (hits.isEmpty()) {
                    yield "当前租户知识库中没有检索到已发布且有效的相关资料。";
                }
                yield hits.stream().map(hit ->
                        "来源：" + hit.title() + "（版本 " + hit.version() + "，"
                                + hit.sourceAuthority() + "）\n" + hit.content()
                ).collect(java.util.stream.Collectors.joining("\n\n"));
            }
            default -> "已识别您的需求类型：" + state.text(AgentState.SKILL_DESCRIPTION)
                    + "。当前演示环境未配置可执行该业务的只读数据接口，"
                    + "请配置模型 API Key 或联系门店工作人员。";
        };
    }

    /**
     * Extracts a VIN, registration plate or deterministic demo vehicle identifier.
     *
     * @param message current user message
     * @return first matching vehicle identifier, or an empty string
     * @implNote Called by the offline vehicle-profile and repair-order fallback branches.
     */
    private String extractVehicleIdentifier(String message) {
        Matcher vinMatcher = VIN_PATTERN.matcher(message);
        if (vinMatcher.find()) {
            return vinMatcher.group();
        }
        Matcher plateMatcher = PLATE_PATTERN.matcher(message);
        return plateMatcher.find() ? plateMatcher.group() : "";
    }

    /**
     * Extracts a concise vehicle catalogue keyword from a pre-sales request.
     *
     * @param message current user message
     * @return recognized model, brand or body-style keyword; otherwise trimmed message
     * @implNote Called by the offline vehicle-sales fallback branch.
     */
    private String extractVehicleModelKeyword(String message) {
        if (message.contains("凯美瑞")) {
            return "Camry";
        }
        if (message.contains("卡罗拉")) {
            return "Corolla";
        }
        if (message.contains("汉兰达")) {
            return "Highlander";
        }
        if (message.contains("家庭") || message.toUpperCase().contains("SUV")) {
            return "SUV";
        }
        if (message.contains("混合动力") || message.contains("新能源")) {
            return "Hybrid";
        }
        if (message.contains("丰田")) {
            return "Toyota";
        }
        for (String keyword : List.of("RAV4", "轿车", "Toyota")) {
            if (message.toLowerCase().contains(keyword.toLowerCase())) {
                return keyword;
            }
        }
        return message.trim();
    }

    /**
     * Extracts a part number or known part-name keyword from the user request.
     *
     * @param message current user message
     * @return concise keyword accepted by the tenant-scoped parts query
     * @implNote Called by the offline parts lookup fallback branch.
     */
    private String extractPartKeyword(String message) {
        Matcher partNumber = Pattern.compile("(?i)DEMO-[A-Z0-9-]+").matcher(message);
        if (partNumber.find()) {
            return partNumber.group();
        }
        for (String keyword : List.of(
                "机油滤清器", "刹车片", "火花塞", "蓄电池", "机油", "空气滤清器"
        )) {
            if (message.contains(keyword)) {
                return keyword;
            }
        }
        return message.trim();
    }

    /**
     * Extracts a canonical model code such as CAMRY-2024.
     *
     * @param message current user message
     * @return canonical model code or empty string when absent
     * @implNote Called by the offline maintenance-plan fallback branch.
     */
    private String extractModelCode(String message) {
        Matcher matcher = Pattern.compile("(?i)[A-Z][A-Z0-9]+-20\\\\d{2}").matcher(message);
        return matcher.find() ? matcher.group().toUpperCase() : "";
    }

    /**
     * Extracts mileage and normalizes 千公里 values to kilometres.
     *
     * @param message current user message
     * @return mileage in kilometres, or null when no mileage was supplied
     * @implNote Called by the offline maintenance-plan fallback branch.
     */
    private Integer extractMileage(String message) {
        Matcher matcher = Pattern.compile("(?i)(\\\\d{1,7})\\\\s*(千公里|公里|km)").matcher(message);
        if (!matcher.find()) {
            return null;
        }
        int value = Integer.parseInt(matcher.group(1));
        return "千公里".equals(matcher.group(2)) ? value * 1000 : value;
    }
}
