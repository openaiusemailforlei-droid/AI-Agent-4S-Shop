package com.foursshop.agent.domain.skill;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Optional;
/** Lightweight progressive-disclosure registry for the dealership's business Skills. */
@Component
public class SkillRegistry {
 private final List<SkillDefinition> skills=List.of(
  new SkillDefinition("vehicle-sales","SALES","车型推荐、配置对比、购车咨询和报价",List.of("买车","车型","配置","报价","优惠","suv"),List.of("vehicle.search","quote.preview")),
  new SkillDefinition("test-drive","SALES","试驾预约与预约查询",List.of("试驾","预约试驾"),List.of("test-drive.availability","test-drive.create")),
  new SkillDefinition("customer","CUSTOMER","客户档案与客户归属查询",List.of("客户","联系方式","客户档案"),List.of("customer.lookup")),
  new SkillDefinition("vehicle-profile","VEHICLE","VIN、车牌、车辆信息和车辆历史",List.of("vin","车牌","车辆信息","车辆历史","我的车"),List.of("vehicle.lookup")),
  new SkillDefinition("maintenance","AFTER_SALES","保养周期、保养项目和保养预约",List.of("保养","保养周期","保养项目"),List.of("maintenance.plan","service.availability","service.booking")),
  new SkillDefinition("repair","AFTER_SALES","故障咨询、维修接待和维修进度",List.of("维修","故障","异响","启动困难","维修进度"),List.of("repair.order.lookup","repair.intake")),
  new SkillDefinition("parts","PARTS","配件适配、库存和价格查询",List.of("配件","零件","库存","零部件"),List.of("parts.search","parts.stock")),
  new SkillDefinition("knowledge","KNOWLEDGE","企业 SOP、车辆手册、质保政策和技术知识检索",List.of("手册","政策","质保","sop","规定","怎么操作"),List.of("knowledge.search"))
 );
 public List<SkillDefinition> list() { return skills; }
 public Optional<SkillDefinition> resolve(String message) {
  String normalized=message.toLowerCase();
  return skills.stream().filter(skill->skill.triggerTerms().stream().anyMatch(term->normalized.contains(term.toLowerCase()))).findFirst();
 }
}