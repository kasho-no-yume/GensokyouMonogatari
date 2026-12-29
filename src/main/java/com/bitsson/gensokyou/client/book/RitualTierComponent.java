package com.bitsson.gensokyou.client.book;

import com.bitsson.gensokyou.balance.BalanceNumbers;
import com.bitsson.gensokyou.config.GensokyouServerConfig;

import com.bitsson.gensokyou.client.ritual.ClientRitualData;
import com.bitsson.gensokyou.ritual.RitualRules;
import com.bitsson.gensokyou.ritual.RitualRecipe;
import com.bitsson.gensokyou.ritual.RitualScaling;
import com.bitsson.gensokyou.ritual.behavior.SunakoScaling;
import com.bitsson.gensokyou.ritual.BousenLanterns;
import com.bitsson.gensokyou.ritual.behavior.BousenBehavior;
import com.bitsson.gensokyou.ritual.behavior.DollOrchestrationScaling;
import com.bitsson.gensokyou.ritual.behavior.ReiyokuBehavior;
import com.bitsson.gensokyou.ritual.behavior.TsukumogamiBehavior;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * 仪式「阶级详情」组件：读取 {@code ritual} + {@code tier}，渲染该阶的**具体参数**
 * （按该阶从 {@link BalanceNumbers} 计算，不写公式、不带类型标签）与该阶配方/供品。
 * 页面本身挂对应阶级门槛（世界进度：下界/末地/幻想乡；4/5 阶为过渡）。
 *
 * <p>complete-ritual-book-entries D3：不再渲染「搭建材料」段；全部文本经
 * {@link #drawWrapped} 自动换行（{@code Font.split}），MUST NOT 因超宽裁切。
 */
public class RitualTierComponent implements ICustomComponent {

    private static final int HEADER_COLOR = 0xFF4A2B6B;
    private static final int BODY_COLOR = 0xFF2A2430;
    private static final int SUBTLE_COLOR = 0xFF666666;
    private static final int WRAP_WIDTH = 116;
    private static final int LINE_HEIGHT = 10;

    private ResourceLocation ritualId;
    private int tier;
    private boolean showRecipes = true;

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        String raw = lookup.apply(IVariable.wrap("#ritual#", registries)).asString("");
        if (raw != null && !raw.isEmpty() && !raw.equals("#ritual#")) {
            ritualId = ResourceLocation.tryParse(raw);
        }
        String tierRaw = lookup.apply(IVariable.wrap("#tier#", registries)).asString("0");
        try {
            tier = Integer.parseInt(tierRaw.trim());
        } catch (NumberFormatException ignored) {
            tier = 0;
        }
        String showRaw = lookup.apply(IVariable.wrap("#show_recipes#", registries)).asString("true");
        showRecipes = showRaw == null || !showRaw.trim().equalsIgnoreCase("false");
    }

    @Override
    public void build(int x, int y, int pageNum) {
    }

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context,
                       float partialTicks, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        int x = 0;
        int y = 6;
        graphics.drawString(mc.font,
                Component.translatable("gensokyou.book.ritual.tier_header", tier),
                x, y, HEADER_COLOR, false);
        y += 13;
        if (ritualId == null || !ClientRitualData.hasData()) {
            graphics.drawString(mc.font, Component.translatable(
                    ritualId == null ? "gensokyou.book.ritual.missing" : "gensokyou.book.ritual.syncing"),
                    x, y, BODY_COLOR, false);
            return;
        }
        var patternOpt = ClientRitualData.rules(ritualId);
        if (patternOpt.isEmpty()) {
            graphics.drawString(mc.font, Component.translatable("gensokyou.book.ritual.no_structure"),
                    x, y, BODY_COLOR, false);
            return;
        }
        RitualRules pattern = patternOpt.get();

        List<Component> params = paramLines(ritualId, tier);
        if (showRecipes) {
            for (RitualRecipe recipe : ClientRitualData.recipesFor(ritualId)) {
                if (recipe.minTier() != tier) {
                    continue;
                }
                Component line = recipe.displayName().copy()
                        .append("  ")
                        .append(Component.translatable("jei.gensokyou.recipe.spirit_cost", recipe.spCost()));
                if (recipe.minPlayerTier() > 0) {
                    line = line.copy().append("  ")
                            .append(Component.translatable("jei.gensokyou.recipe.player_tier", recipe.minPlayerTier()));
                }
                params.add(line);
            }
        }
        if (!params.isEmpty()) {
            y = drawWrapped(graphics, mc, Component.translatable("gensokyou.book.ritual.params"),
                    x, y, SUBTLE_COLOR);
            for (Component line : params) {
                y = drawWrapped(graphics, mc, line, x, y, BODY_COLOR);
            }
        }

        List<Component> offers = new ArrayList<>();
        for (RitualRules.Offering offering : pattern.requirements()) {
            String itemName = offering.item().item() != null
                    ? new net.minecraft.world.item.ItemStack(offering.item().item())
                            .getHoverName().getString()
                    : "#" + offering.item().tag().location();
            Component consume = switch (offering.consume()) {
                case NONE -> Component.translatable("gensokyou.book.ritual.consume.none");
                case ON_ACTIVATE -> Component.translatable("gensokyou.book.ritual.consume.activate");
                case PERIODIC -> Component.translatable("gensokyou.book.ritual.consume.periodic",
                        offering.period() / 20);
            };
            offers.add(Component.translatable("gensokyou.book.ritual.offering", itemName, consume));
        }
        if (!offers.isEmpty()) {
            if (!params.isEmpty()) {
                y += 3;
            }
            y = drawWrapped(graphics, mc, Component.translatable("gensokyou.book.ritual.offerings_label"),
                    x, y, SUBTLE_COLOR);
            for (Component line : offers) {
                y = drawWrapped(graphics, mc, line, x, y, BODY_COLOR);
            }
        }
    }

    /** 该阶具体参数（从 config 现算，避免在书里写公式）。 */
    private static List<Component> paramLines(ResourceLocation id, int tier) {
        List<Component> out = new ArrayList<>();
        int L = Math.max(0, tier);
        switch (id.getPath()) {
            case "kagutsuchi_flame_circle" -> {
                add(out, "产灵", secs(GensokyouServerConfig.KAGUTSUICHI_BASE_RATE_PER_SECOND.get() * pow(4, L)));
                add(out, "输出上限", secs(GensokyouServerConfig.KAGUTSUICHI_BASE_OUT_RATE_PER_SECOND.get() * pow(4, L)));
                add(out, "缓存", compact(GensokyouServerConfig.KAGUTSUICHI_BASE_CAPACITY.get() * pow(10, L)));
            }
            case "yumewatari_circle" -> {
                add(out, "每次睡觉产灵", compact(GensokyouServerConfig.YUMEWATARI_PRODUCTION_PER_SLEEPER.get() * pow(4, L)));
                add(out, "输出上限", compact(GensokyouServerConfig.YUMEWATARI_OUT_RATE_PER_SECOND.get()) + " /秒");
                add(out, "缓存", compact(GensokyouServerConfig.YUMEWATARI_BASE_CAPACITY.get() * pow(4, L)));
            }
            case "haniyasu_circle", "kukunochi_circle", "kaya_no_hime_circle" -> {
                add(out, "受灵上限", compact(GensokyouServerConfig.SACRIFICE_SPIRIT_IN_RATE.get()) + " /秒");
                add(out, "缓存", compact(GensokyouServerConfig.SACRIFICE_BASE_CAPACITY.get() * pow(4, L)));
                add(out, "每次结算", "耗灵 " + compact(GensokyouServerConfig.SACRIFICE_BASE_SP_COST.get()
                        * pow(GensokyouServerConfig.SACRIFICE_SP_COST_MULT.get(), L))
                        + "，产出 " + compact(BalanceNumbers.SACRIFICE_BASE_COUNT
                        * pow(GensokyouServerConfig.SACRIFICE_COUNT_MULT.get(), L)) + " 件");
                add(out, "冷却", (GensokyouServerConfig.SACRIFICE_COOLDOWN_TICKS.get() / 20) + " 秒");
            }
            case "oyamatsumi_circle" -> {
                add(out, "受灵上限", compact(GensokyouServerConfig.SACRIFICE_SPIRIT_IN_RATE.get()) + " /秒");
                add(out, "缓存", compact(GensokyouServerConfig.SACRIFICE_BASE_CAPACITY.get() * pow(4, L)));
                long cost = GensokyouServerConfig.SACRIFICE_BASE_SP_COST.get()
                        * pow(GensokyouServerConfig.SACRIFICE_SP_COST_MULT.get(), L);
                long stone = (long) BalanceNumbers.OYAMATSUMI_STONE_BASE_COUNT
                        * pow(GensokyouServerConfig.OYAMATSUMI_STONE_COUNT_MULT.get(), L);
                long mineral = (long) BalanceNumbers.OYAMATSUMI_MINERAL_BASE_COUNT
                        * pow(GensokyouServerConfig.OYAMATSUMI_MINERAL_COUNT_MULT.get(), L);
                long total = stone + mineral;
                add(out, "每次结算", "耗灵 " + compact(cost) + "，石料 " + compact(stone)
                        + " + 矿物 " + compact(mineral) + "，合计 " + compact(total) + " 件");
                add(out, "冷却", (GensokyouServerConfig.SACRIFICE_COOLDOWN_TICKS.get() / 20) + " 秒");
            }
            case "watatsumi_circle" -> {
                add(out, "受灵上限", compact(GensokyouServerConfig.SACRIFICE_SPIRIT_IN_RATE.get()) + " /秒");
                add(out, "缓存", compact(GensokyouServerConfig.SACRIFICE_BASE_CAPACITY.get() * pow(4, L)));
                add(out, "每次结算", "耗灵 " + compact(GensokyouServerConfig.SACRIFICE_BASE_SP_COST.get()
                        * pow(GensokyouServerConfig.SACRIFICE_SP_COST_MULT.get(), L))
                        + "，产出 " + compact(BalanceNumbers.WATATSUMI_BASE_COUNT
                        * pow(GensokyouServerConfig.WATATSUMI_COUNT_MULT.get(), L)) + " 件");
                String cd = "冷却 " + (GensokyouServerConfig.WATATSUMI_BASE_COOLDOWN_TICKS.get() / 20) + " 秒";
                if (L >= 2) {
                    cd += "；宝藏冷却 " + (GensokyouServerConfig.WATATSUMI_BONUS_COOLDOWN_TICKS.get() / 20) + " 秒";
                }
                add(out, "冷却", cd);
            }
            case "shujou_yoroku_circle" -> {
                add(out, "缓存", compact((long) GensokyouServerConfig.SHUJOU_BASE_CAPACITY.get()
                        * pow(GensokyouServerConfig.SHUJOU_CAPACITY_MULT.get(), L)));
                add(out, "受灵上限", compact(GensokyouServerConfig.SHUJOU_SPIRIT_IN_RATE.get()) + " /秒");
                add(out, "周期", (GensokyouServerConfig.SHUJOU_CYCLE_TICKS.get() / 20) + " 秒");
                add(out, "每种耗灵", compact((long) GensokyouServerConfig.SHUJOU_BASE_SP_COST.get()
                        * pow(GensokyouServerConfig.SHUJOU_SP_COST_MULT.get(), L)));
                String loot = "模拟抢夺 " + GensokyouServerConfig.SHUJOU_LOOTING_LEVEL.get();
                if (L >= 2) {
                    loot += "；产出 ×" + GensokyouServerConfig.SHUJOU_L2_OUTPUT_MULT.get();
                }
                add(out, "产出", loot);
            }
            case "chinkon_hanshou_circle" -> {
                long cap = (long) GensokyouServerConfig.CHINKON_BASE_CAPACITY.get();
                for (int i = 1; i < L; i++) {
                    cap *= GensokyouServerConfig.CHINKON_CAPACITY_MULT.get();
                }
                add(out, "缓存", compact(cap));
                add(out, "受灵上限", compact(GensokyouServerConfig.CHINKON_SPIRIT_IN_RATE.get()) + " /秒");
                add(out, "耗灵(品阶1)", compact((long) GensokyouServerConfig.CHINKON_BASE_SP_COST.get()));
                add(out, "耗灵放大", "×" + GensokyouServerConfig.CHINKON_SP_COST_MULT.get() + "^(残魂品阶-1)");
                add(out, "产出", "碎符卡星 " + GensokyouServerConfig.CHINKON_STAR_MIN.get()
                        + "~" + GensokyouServerConfig.CHINKON_STAR_MAX.get()
                        + "、主题信物 " + GensokyouServerConfig.CHINKON_SIGNATURE_MIN.get()
                        + "~" + GensokyouServerConfig.CHINKON_SIGNATURE_MAX.get());
            }
            case "houjouno_teihou_circle" -> {
                int slots = switch (L) {
                    case 1 -> 8;
                    case 2 -> 12;
                    default -> 4;
                };
                long capacity = RitualScaling.scale(
                        GensokyouServerConfig.HOUJOUNO_TEIHOU_BASE_CAPACITY.get(),
                        GensokyouServerConfig.HOUJOUNO_TEIHOU_CAPACITY_MULTIPLIER.get(), L);
                long inRate = RitualScaling.scale(
                        GensokyouServerConfig.HOUJOUNO_TEIHOU_BASE_IN_RATE_PER_SECOND.get(),
                        GensokyouServerConfig.HOUJOUNO_TEIHOU_IN_RATE_MULTIPLIER.get(), L);
                long unitCost = RitualScaling.scale(
                        GensokyouServerConfig.HOUJOUNO_TEIHOU_BASE_COST_PER_PEDESTAL.get(),
                        GensokyouServerConfig.HOUJOUNO_TEIHOU_COST_MULTIPLIER.get(), L);
                long totalCost = RitualScaling.saturatingMultiply(unitCost, slots);
                long samples = RitualScaling.scale(
                        BalanceNumbers.HOUJOUNO_TEIHOU_BASE_SAMPLE_COUNT,
                        GensokyouServerConfig.HOUJOUNO_TEIHOU_SAMPLE_COUNT_MULTIPLIER.get(), L);
                add(out, "缓存", compact(capacity));
                add(out, "受灵上限", compact(inRate) + " /秒");
                add(out, "单台耗灵", compact(unitCost));
                add(out, "满台耗灵", compact(totalCost));
                add(out, "每台采样", compact(samples) + " 次");
                add(out, "冷却", ((GensokyouServerConfig.HOUJOUNO_TEIHOU_CYCLE_TICKS.get() + 19) / 20) + " 秒");
            }
            case "sunako_circle" -> {
                // 祭品台数取自 sunako_circle pattern 的四重展开结果（4 / 4 / 8），与结构同源；
                // 数值一律走 SunakoScaling（3 阶容量与受灵都是显式值，不能用 base×mult^L 外推）
                int slots = switch (L) {
                    case 1 -> 4;
                    case 2 -> 4;
                    default -> 8;
                };
                long capacity = SunakoScaling.capacityOf(L);
                long inRate = SunakoScaling.inRateOf(L);
                long unitCost = SunakoScaling.unitCostOf(L);
                add(out, "缓存", compact(capacity));
                add(out, "受灵上限", compact(inRate) + " /秒");
                add(out, "单瓶耗灵", compact(unitCost));
                add(out, "满台耗灵", compact(SunakoScaling.batchCost(slots, L)));
                add(out, "满缓存可炼", compact(capacity / Math.max(1L, unitCost)) + " 瓶");
                add(out, "祭品台", slots + " 台");
            }
            case "shiken_circle" -> {
                // 思兼神封：祭品台恒 4（pattern 1 阶声明 1 个 P、四重展开，2/3 阶增量继承）。
                // 数值一律走 OmoikaneScaling（3 阶容量与受灵都是显式值，不能外推）。
                long capacity = com.bitsson.gensokyou.ritual.behavior.OmoikaneScaling.capacityOf(L);
                long inRate = com.bitsson.gensokyou.ritual.behavior.OmoikaneScaling.inRateOf(L);
                long unitCost = com.bitsson.gensokyou.ritual.behavior.OmoikaneScaling.unitCostOf(L);
                add(out, "缓存", compact(capacity));
                add(out, "受灵上限", compact(inRate) + " /秒");
                add(out, "单条耗灵", compact(unitCost));
                add(out, "满批耗灵", compact(unitCost * 8L) + "（8 条）");
                add(out, "祭品台", "4 台");
                add(out, "词条等级", switch (L) {
                    case 1 -> "合并 ≤ 上限；随机全 1 级";
                    case 2 -> "合并 ≤ 上限；随机 1~上限";
                    default -> "全词条超限为上限+1";
                });
            }
            case "nichirin_circle" -> {
                add(out, "峰值产灵", secs(GensokyouServerConfig.NICHIRIN_BASE_RATE_PER_SECOND.get() * pow(4, L)));
                add(out, "输出上限", compact(GensokyouServerConfig.NICHIRIN_OUT_RATE_PER_SECOND.get()) + " /秒");
                add(out, "缓存", compact(GensokyouServerConfig.NICHIRIN_BASE_CAPACITY.get() * pow(4, L)));
            }
            case "tsukikage_circle" -> {
                add(out, "峰值产灵", secs(GensokyouServerConfig.TSUKIKAGE_BASE_RATE_PER_SECOND.get() * pow(4, L)));
                add(out, "输出上限", compact(GensokyouServerConfig.TSUKIKAGE_OUT_RATE_PER_SECOND.get()) + " /秒");
                add(out, "缓存", compact(GensokyouServerConfig.TSUKIKAGE_BASE_CAPACITY.get() * pow(4, L)));
            }
            case "sukima_ferry" -> {
                var fares = com.bitsson.gensokyou.ritual.ferry.FerryFares.current();
                out.add(Component.translatable("gensokyou.book.ritual.ferry.capacity", compact((L == 4
                        ? GensokyouServerConfig.FERRY_CAPACITY_4 : GensokyouServerConfig.FERRY_CAPACITY_3).get())));
                out.add(Component.translatable("gui.gensokyou.ferry.input", compact((L == 4
                        ? GensokyouServerConfig.FERRY_INPUT_4 : GensokyouServerConfig.FERRY_INPUT_3).get())));
                out.add(Component.translatable("gensokyou.book.ritual.ferry.local", compact(fares.unit()), compact(fares.maximum())));
                if (L == 4) out.add(Component.translatable("gensokyou.book.ritual.ferry.cross", compact(fares.cross())));
            }
            case "doll_orchestration_circle" -> {
                ModelRitualLayout.forPattern(id, L).ifPresent(layout -> out.add(Component.translatable(
                        "gensokyou.book.ritual.doll.stands", layout.slotOrder().size())));
                out.add(Component.translatable("gensokyou.book.ritual.doll.capacity", DollOrchestrationScaling.capacity(L)));
                out.add(Component.translatable("gensokyou.book.ritual.doll.input", DollOrchestrationScaling.inRatePerSecond(L)));
            }
            case "wujinzang_circle" -> {
                add(out, "缓存", compact((long) GensokyouServerConfig.WUJINZANG_BASE_CAPACITY.get()
                        * pow(GensokyouServerConfig.WUJINZANG_MULT.get(), L)));
                add(out, "受灵上限", compact(GensokyouServerConfig.WUJINZANG_IN_RATE.get()) + " /秒");
                add(out, "运行耗灵", compact((long) GensokyouServerConfig.WUJINZANG_BASE_DRAIN.get()
                        * pow(GensokyouServerConfig.WUJINZANG_MULT.get(), L)) + " /秒");
            }
            case "kanayamahiko_circle" -> {
                long divisor = Math.max(1L, pow(GensokyouServerConfig.KANAYAMAHIKO_DURATION_LEVEL_DIVISOR.get(), L));
                long durationTicks = Math.max(1L, (GensokyouServerConfig.KANAYAMAHIKO_BASE_DURATION_SECONDS.get() * 20L
                        + divisor - 1L) / divisor);
                add(out, "熔炼时间", String.format(java.util.Locale.ROOT, "%.1f", durationTicks / 20.0D) + " 秒");
                add(out, "单件耗灵", compact((long) GensokyouServerConfig.KANAYAMAHIKO_BASE_DRAIN_PER_SECOND.get()
                        * pow(GensokyouServerConfig.KANAYAMAHIKO_POWER_MULTIPLIER.get(), L)) + " /秒");
                add(out, "缓存", compact((long) GensokyouServerConfig.KANAYAMAHIKO_BASE_CAPACITY.get()
                        * pow(GensokyouServerConfig.KANAYAMAHIKO_CAPACITY_MULTIPLIER.get(), L)));
                add(out, "受灵上限", compact((long) GensokyouServerConfig.KANAYAMAHIKO_BASE_ROUTED_INPUT_PER_SECOND.get()
                        * pow(GensokyouServerConfig.KANAYAMAHIKO_IN_RATE_MULTIPLIER.get(), L)) + " /秒");
            }
            case "zaohua_circle" -> add(out, "受灵上限", compact((long) GensokyouServerConfig.ZAOHUA_SPIRIT_IN_RATE_BASE.get()
                    * pow(GensokyouServerConfig.ZAOHUA_SPIRIT_IN_RATE_MULT.get(), L)) + " /秒");
            case "kami_no_megumi_circle" -> add(out, "受灵上限", compact(GensokyouServerConfig.GRACE_SPIRIT_IN_RATE.get()) + " /秒");
            case "bafang_guiyuan_circle" -> add(out, "可托管核心", "tier ≤ " + L + " 的灵力核心");
            case "tsukumogami_no_tsuka" -> {
                // 数值全部现算自 config（与行为侧同一组静态函数口径），不写公式。
                add(out, "产灵", secs(TsukumogamiBehavior.ratePerSlotPerSecond(L)) + " /秒");
                add(out, "输出上限", secs(TsukumogamiBehavior.outRatePerSecond(L)) + " /秒");
                add(out, "缓存", compact(TsukumogamiBehavior.capacity(L)));
            }
            case "reiyoku_circle" -> {
                // 数值全部现算自 config（与行为侧同一组静态函数口径），不写公式。
                add(out, "缓存", compact(ReiyokuBehavior.capacity(L)));
                add(out, "受灵上限", compact(ReiyokuBehavior.inRate(L)) + " /秒");
                add(out, "注灵速率", compact((long) Math.round(ReiyokuBehavior.chargePerSecond(L)))
                        + " /秒");
                add(out, "兑换比", ReiyokuBehavior.cachePerSpirit() + " 灵力 : 1");
            }
            case "bousen_circle" -> {
                // 数值全部现算自 config（与行为侧同一组静态函数口径），不写公式。
                // 三档均非等比序列，故一律走分阶表而非 base × 4^L。
                add(out, "产灵", compact(BousenBehavior.produceRatePerSecond(L)) + " /秒");
                add(out, "缓存", compact(BousenBehavior.capacityOf(L)));
                add(out, "供灵上限", compact(BousenBehavior.outRateOf(L)) + " /秒");
                add(out, "蜡烛", bousenCandleCount(id, L) + " 盏");
                add(out, "单盏熄灭率", BousenBehavior.trimPercent(BousenBehavior.extinguishChance(L))
                        + "% / " + (BousenBehavior.extinguishPeriodTicks() / 20) + " 秒");
            }
            case "resonance_relay" -> {
                long scale = pow(2, Math.max(0, L - 2));
                add(out, "输入连接", String.valueOf(GensokyouServerConfig.RESONANCE_BASE_IN_QUOTA.get() * scale));
                add(out, "输出连接", String.valueOf(GensokyouServerConfig.RESONANCE_BASE_OUT_QUOTA.get() * scale));
                add(out, "连接半径", (GensokyouServerConfig.RESONANCE_BASE_RADIUS.get() * scale) + " 格");
            }
            case "barrier_break_circle" -> {
                // 单一阶级，故各项不随 L 变化；数值全部现算自 config，不写公式。
                // 受灵上限一行刻意不填数值——它等于八方归元的聚合输出，随托管核而变，
                // 写死任何数字都是谎报；且在阶门槛（末地）之前尚无可用的二阶灵核。
                add(out, "结界缓存", compact(GensokyouServerConfig.BARRIER_CAPACITY.get()));
                add(out, "自然流失", compact(GensokyouServerConfig.BARRIER_DRAIN_PER_SECOND.get()) + " /秒");
                add(out, "受灵上限", "视归元托管数而定");
                add(out, "建议备料", compact(GensokyouServerConfig.BARRIER_SUPPLY_HINT.get()));
            }
            default -> {
            }
        }
        return out;
    }

    /** 忘川该阶蜡烛数（从已同步的 pattern 切片本地枚举，零世界访问）。 */
    private static int bousenCandleCount(ResourceLocation id, int level) {
        return ModelRitualLayout.forPattern(id, level)
                .map(layout -> BousenLanterns.offsets(layout).size())
                .orElse(0);
    }

    private static void add(List<Component> list, String label, String value) {        list.add(Component.literal(label + "：" + value));
    }

    private static String secs(double v) {
        return compact((long) v) + " /秒";
    }

    private static long pow(long base, int exp) {
        long r = 1L;
        for (int i = 0; i < exp; i++) {
            r *= base;
        }
        return r;
    }

    /** 大数紧凑显示：1.2 万 / 3.4 亿 / 1.2 万亿。 */
    private static String compact(long v) {
        if (v < 10_000L) {
            return Long.toString(v);
        }
        String[] units = {"万", "亿", "万亿"};
        double d = v;
        int u = -1;
        while (d >= 10_000D && u < units.length - 1) {
            d /= 10_000D;
            u++;
        }
        return String.format("%.1f%s", d, units[u]);
    }

    /** 按页宽自动换行绘制文本，返回下一行的 y。 */
    private static int drawWrapped(GuiGraphics graphics, Minecraft mc, Component text,
                                   int x, int y, int color) {
        List<FormattedCharSequence> lines = mc.font.split(text, WRAP_WIDTH);
        for (FormattedCharSequence line : lines) {
            graphics.drawString(mc.font, line, x, y, color, false);
            y += LINE_HEIGHT;
        }
        return y;
    }
}
