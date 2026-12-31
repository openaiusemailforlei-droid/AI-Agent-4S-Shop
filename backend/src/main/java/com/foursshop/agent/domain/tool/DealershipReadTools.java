package com.foursshop.agent.domain.tool;

import com.foursshop.agent.application.DealershipQueryService;
import com.foursshop.agent.application.KnowledgeRetrievalService;
import com.foursshop.agent.infrastructure.persistence.record.MaintenancePlanSummary;
import com.foursshop.agent.infrastructure.persistence.record.PartSummary;
import com.foursshop.agent.infrastructure.persistence.record.RepairOrderSummary;
import com.foursshop.agent.infrastructure.persistence.record.VehicleSummary;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Spring AI read-only function tools for dealership data.
 *
 * <p>Only query operations are exposed. There are deliberately no booking,
 * order-update, stock-adjustment or customer-mutation tools in this class.</p>
 */
@Component
public class DealershipReadTools {

    private final DealershipQueryService queryService;
    private final KnowledgeRetrievalService knowledgeRetrievalService;

    /**
     * Creates the tool adapter.
     *
     * @param queryService tenant-scoped dealership query service
     * @implNote Called by Spring dependency injection. The instance is passed
     *           explicitly to ChatClient for the selected chat request.
     */
    public DealershipReadTools(
            DealershipQueryService queryService,
            KnowledgeRetrievalService knowledgeRetrievalService
    ) {
        this.queryService = queryService;
        this.knowledgeRetrievalService = knowledgeRetrievalService;
    }

    /**
     * Looks up vehicle records using VIN, plate number, brand or model.
     *
     * @param keyword search value provided by the model
     * @return matching vehicle records from the demo tenant
     * @implNote Called by Spring AI's tool-calling runtime when the LLM selects
     *           {@code vehicle_lookup}; delegates to DealershipQueryService.
     */
    @Tool(name = "vehicle_lookup",
            description = "只读查询车辆档案。可按 VIN、车牌号、品牌或车型搜索；不得猜测不存在的车辆。")
    public List<VehicleSummary> lookupVehicle(
            @ToolParam(description = "VIN、车牌号、品牌或车型关键词") String keyword
    ) {
        return queryService.searchVehicles(keyword, 10);
    }

    /**
     * Searches the pre-sales vehicle catalogue by model, brand or feature.
     *
     * @param keyword search keyword selected from the customer request
     * @return matching active model configurations
     * @implNote Called by Spring AI when the model selects vehicle_model_search,
     *           or directly by the deterministic fallback when no model is configured.
     */
    @Tool(name = "vehicle_model_search",
            description = "只读查询当前门店已启用的车型目录、年款、配置、动力类型和座位数；不提供实时价格或库存承诺。")
    public List<com.foursshop.agent.infrastructure.persistence.record.VehicleModelSummary>
    searchVehicleModels(
            @ToolParam(description = "车型名称、品牌、车身类型或特征关键词") String keyword
    ) {
        return queryService.searchVehicleModels(keyword, 10);
    }

    /**
     * Looks up repair orders and their latest persisted status.
     *
     * @param keyword repair order number, VIN or plate number
     * @return matching repair order records
     * @implNote Called by Spring AI's tool-calling runtime when the LLM selects
     *           {@code repair_order_lookup}; delegates to DealershipQueryService.
     */
    @Tool(name = "repair_order_lookup",
            description = "只读查询维修工单。可按工单号、VIN 或车牌号搜索；只返回数据库中真实存在的记录。")
    public List<RepairOrderSummary> lookupRepairOrder(
            @ToolParam(description = "维修工单号、VIN 或车牌号") String keyword
    ) {
        return queryService.searchRepairOrders(keyword, 10);
    }

    /**
     * Searches the spare-part catalogue and recorded stock quantities.
     *
     * @param keyword part number, part name or brand
     * @return matching part catalogue and inventory records
     * @implNote Called by Spring AI's tool-calling runtime when the LLM selects
     *           {@code parts_search}; delegates to DealershipQueryService.
     */
    @Tool(name = "parts_search",
            description = "只读查询配件目录、数据库记录的单价和库存数量。不得把查询结果解释为实时锁定库存。")
    public List<PartSummary> searchParts(
            @ToolParam(description = "配件编号、名称或品牌关键词") String keyword
    ) {
        return queryService.searchParts(keyword, 10);
    }

    /**
     * Retrieves maintenance items for a canonical model code and mileage.
     *
     * @param modelCode canonical model code, for example CAMRY-2024
     * @param mileageKm current mileage in kilometres
     * @return maintenance plans covering the supplied mileage
     * @implNote Called by Spring AI's tool-calling runtime when the LLM selects
     *           {@code maintenance_plan_lookup}; delegates to DealershipQueryService.
     */
    @Tool(name = "maintenance_plan_lookup",
            description = "只读查询指定车型和当前里程适用的保养计划。必须使用明确的车型代码和里程，不能推测。")
    public List<MaintenancePlanSummary> getMaintenancePlan(
            @ToolParam(description = "车型代码，例如 CAMRY-2024") String modelCode,
            @ToolParam(description = "当前车辆里程，单位公里") int mileageKm
    ) {
        return queryService.findMaintenancePlans(modelCode, mileageKm);
    }

    /**
     * Retrieves published dealership knowledge from the tenant's Milvus index.
     *
     * @param query natural-language question
     * @param domain business domain such as AFTER_SALES or VEHICLE
     * @return source-grounded knowledge passages with document/version references
     * @implNote Called by Spring AI when the model selects knowledge_search.
     */
    @Tool(name = "knowledge_search",
            description = "只检索当前租户已发布且在有效期内的企业知识库内容。返回内容包含来源文档和版本。")
    public List<KnowledgeRetrievalService.KnowledgeHit> searchKnowledge(
            @ToolParam(description = "需要检索的自然语言问题") String query,
            @ToolParam(description = "业务领域，例如 AFTER_SALES、VEHICLE、SALES；不确定时传 GENERAL",
                    required = false) String domain
    ) {
        return knowledgeRetrievalService.search(query, domain, 5);
    }
}
