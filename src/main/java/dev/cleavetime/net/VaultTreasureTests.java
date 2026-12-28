package dev.cleavetime.net;

import com.mojang.authlib.GameProfile;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.vault.VaultCast;
import dev.cleavetime.vault.VaultPattern;
import dev.cleavetime.vault.VaultTraits;
import dev.cleavetime.vault.VaultTreasure;
import dev.cleavetime.ward.WardGeometry;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static dev.cleavetime.vault.VaultTreasure.*;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class VaultTreasureTests {
    private static ItemStack stack(VaultTreasure weapon) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(weapon.id()).orElseThrow());
    }

    // GameTestHelper's mock is always creative. Use a survival connection for real wear and damage.
    private static final class Arena implements AutoCloseable {
        final ServerPlayer p;
        final List<Mob> targets=new ArrayList<>();
        Arena(GameTestHelper t,int height) {
            var l=t.getLevel();
            var id=UUID.randomUUID();
            var cookie=CommonListenerCookie.createInitial(new GameProfile(id,"vault"+id.toString().substring(0,8)),false);
            p=new ServerPlayer(l.getServer(),l,cookie.gameProfile(),cookie.clientInformation());
            var connection=new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            l.getServer().getPlayerList().placeNewPlayer(connection,p,cookie);
            p.setGameMode(GameType.SURVIVAL);
            var at=Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3,height,3)));
            p.moveTo(at.x,at.y,at.z,0,0);
            p.setNoGravity(true);
            p.getInventory().clearContent();
            p.getInventory().selected=0;
            SpellNet.handle(p,Action.SELECT_VAULT);
            t.assertTrue(!p.isCreative() && SpellNet.state(p).mode()==SpellNet.Mode.VAULT,"survival key selection");
        }
        Mob mob(EntityType<? extends Mob> type,double z) {
            var l=p.serverLevel();
            var e=type.create(l);
            e.setNoAi(true);
            e.setNoGravity(true);
            e.setPos(p.position().add(0,0,z));
            e.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));
            e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            e.setHealth(500);
            l.addFreshEntity(e);
            targets.add(e);
            return e;
        }
        ItemStack offer(VaultTreasure weapon) {
            var s=stack(weapon);
            p.setItemInHand(InteractionHand.OFF_HAND,s);
            return s;
        }
        void tap() {
            SpellNet.handle(p,Action.VAULT_PRESS);
            SpellNet.handle(p,Action.VAULT_RELEASE);
        }
        void arm(VaultTreasure weapon) {
            p.setItemInHand(InteractionHand.MAIN_HAND,stack(weapon));
            for (int i=0;i<20;i++) p.doTick();
        }
        void vulnerable() { for (int i=0;i<65;i++) p.tick(); }
        @Override public void close() {
            SpellNet.leave(p);
            p.discard();
            targets.forEach(Mob::discard);
        }
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void allGateIdentitiesRemainStable(GameTestHelper t) {
        int[] ordinary=new int[24], sky=new int[24];
        for (int slot=0;slot<1078;slot++) {
            int i=slot>=78 ? slot-78 : slot;
            int expected=(i+7*(i/24))%24;
            int actual=VaultTreasure.forSlot(slot).ordinal();
            t.assertTrue(actual==expected,"old gate changed "+slot+" to "+actual);
            if (slot<72) ordinary[actual]++;
            if (slot>=78) sky[actual]++;
        }
        for (int i=0;i<24;i++)
            t.assertTrue(ordinary[i]==3 && (sky[i]==41 || sky[i]==42),"old rank "+i);
        t.assertTrue(VaultTreasure.forSlot(89)==SKYNEEDLE && VaultTreasure.forSlot(97)==FROSTSPIRE
                && VaultTreasure.forSlot(1077)==RIPPLE,"legacy canopy sentinels");
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void diamondRecipesYieldExactlyOneOfEach(GameTestHelper t) {
        var l=t.getLevel();
        Item[] rows={Items.FEATHER,Items.FLINT,Items.COPPER_INGOT,Items.INK_SAC,Items.QUARTZ,Items.AMETHYST_SHARD};
        Item[] cols={Items.REDSTONE,Items.LAPIS_LAZULI,Items.GLOWSTONE_DUST,Items.SNOWBALL,Items.ENDER_PEARL};
        int[][] ids={{1,7,16,22,25},{2,9,14,23,26},{3,8,13,21,27},{4,11,18,24,28},{6,10,15,19,29},{5,12,17,20,30}};
        for (int i=0;i<rows.length;i++) for (int j=0;j<cols.length;j++) {
            var input=CraftingInput.of(3,3,List.of(new ItemStack(rows[i]),new ItemStack(Items.DIAMOND),new ItemStack(cols[j]),
                    new ItemStack(Items.GOLD_INGOT),new ItemStack(Items.DIAMOND),ItemStack.EMPTY,
                    ItemStack.EMPTY,new ItemStack(Items.STICK),ItemStack.EMPTY));
            var recipe=l.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,l).orElseThrow();
            var result=recipe.value().assemble(input,l.registryAccess());
            t.assertTrue(result.getCount()==1 && !result.isEnchanted() && result.getDamageValue()==0
                    && VaultTreasure.of(result)==VaultTreasure.values()[ids[i][j]-1],"recipe "+i+"/"+j);
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void legacyDrawStowRequiresRealSlotAndLease(GameTestHelper t) {
        try (var a=new Arena(t,65)) {
            var p=a.p;
            var reg=t.getLevel().registryAccess();
            var ops=reg.createSerializationContext(NbtOps.INSTANCE);
            var blade=stack(SKYNEEDLE);
            blade.setDamageValue(93);
            blade.set(DataComponents.CUSTOM_NAME,Component.literal("Sky / 12"));
            blade.enchant(reg.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS),3);
            var saved=ItemStack.CODEC.encodeStart(ops,blade).getOrThrow();
            var original=ItemStack.CODEC.parse(ops,saved).getOrThrow();
            var inv=p.getInventory();
            inv.setItem(16,original);
            var request=new VaultDraw(16,CleaveTime.id("vault_skyneedle"));
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                VaultDraw.CODEC.encode(buf,request);
                t.assertTrue(buf.readableBytes()<48 && request.equals(VaultDraw.CODEC.decode(buf)) && !buf.isReadable(),"draw wire");
            } finally { buf.release(); }
            request.handle(p);
            MindMenu.input(p,MindMenu.OPEN);
            new VaultDraw(16,MERODACH.id()).handle(p);
            t.assertTrue(inv.getItem(16)==original && p.getMainHandItem().isEmpty(),"unleased or stale draw");
            MindMenu.input(p,MindMenu.OPEN);
            request.handle(p);
            request.handle(p);
            t.assertTrue(inv.getItem(16).isEmpty() && p.getMainHandItem()==original && !MindMenu.ownsMenu(p),"did not move original");
            p.setShiftKeyDown(true);
            var stow=new VaultDraw(-1,SKYNEEDLE.id());
            stow.handle(p);
            stow.handle(p);
            t.assertTrue(inv.getItem(16)==original && p.getMainHandItem().isEmpty()
                    && saved.equals(ItemStack.CODEC.encodeStart(ops,original).getOrThrow()),"lost legacy name, wear or enchantments");
            MindMenu.input(p,MindMenu.OPEN);
            request.handle(p);
            for (int i=1;i<36;i++) inv.setItem(i,new ItemStack(Items.STONE));
            stow.handle(p);
            t.assertTrue(p.getMainHandItem()==original,"full pack replaced an item");
            inv.setItem(11,ItemStack.EMPTY);
            stow.handle(p);
            t.assertTrue(inv.getItem(11)==original && inv.getItem(16).is(Items.STONE)
                    && VaultDraw.owned(p).equals(List.of(11)),"fallback overwrote or duplicated an item");
            t.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void tapComparesUnchangedDamageSwapAndBlockedHits(GameTestHelper t) {
        var l=t.getLevel();
        var cases=new ArrayList<Arena>();
        var mobs=new ArrayList<Mob>();
        for (int i=0;i<5;i++) {
            var a=new Arena(t,85+12*i);
            cases.add(a);
            var target=a.mob(EntityType.VINDICATOR,12);
            mobs.add(target);
            if (i==4) target.setInvulnerable(true);
            if (i>0) a.offer(FROSTSPIRE);
            SpellNet.handle(a.p,Action.VAULT_PRESS);
            if (i==2) a.offer(FROSTSPIRE);
            SpellNet.handle(a.p,Action.VAULT_RELEASE);
        }
        var wall=BlockPos.containing(cases.get(3).p.getEyePosition().add(0,0,7));
        for (int x=-2;x<=2;x++) l.setBlockAndUpdate(wall.offset(x,0,0),Blocks.GLASS.defaultBlockState());
        t.runAfterDelay(13,()->{
            try {
                for (int i=0;i<5;i++) {
                    var e=mobs.get(i);
                    var p=cases.get(i).p;
                    t.assertTrue(e.getHealth()==(i<3?490:500) && e.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)==(i==1),
                            "tap "+i+" health "+e.getHealth()+" frost "+e.hasEffect(MobEffects.MOVEMENT_SLOWDOWN));
                    t.assertTrue(p.getOffhandItem().getDamageValue()==(i==0||i==2?0:1),"tap wear "+i);
                }
                t.succeed();
            } finally {
                for (int x=-2;x<=2;x++) l.removeBlock(wall.offset(x,0,0),false);
                cases.forEach(Arena::close);
            }
        });
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void merodachWeakensOneSwordAndForgetsSwaps(GameTestHelper t) {
        var l=t.getLevel();
        for (int i=0;i<3;i++) try (var a=new Arena(t,158)) {
            var foe=a.mob(EntityType.VINDICATOR,2);
            var victim=a.mob(EntityType.VINDICATOR,5);
            victim.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);
            var sword=new ItemStack(Items.IRON_SWORD);
            if (i!=2) foe.setItemSlot(EquipmentSlot.MAINHAND,sword);
            a.arm(MERODACH);
            a.p.attack(foe);
            if (i>0) {
                foe.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
                foe.setItemSlot(EquipmentSlot.MAINHAND,sword);
            }
            victim.hurt(l.damageSources().mobAttack(foe),8);
            t.assertTrue(victim.getHealth()==(i==0 ? 496 : 492),"sword mark "+i+" health "+victim.getHealth());
            victim.invulnerableTime=0;
            victim.hurt(l.damageSources().mobAttack(foe),8);
            t.assertTrue(victim.getHealth()==(i==0 ? 488 : 484) && sword.getDamageValue()==0,"repeated mark or damaged gear");
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void dainsleifRequiresAWoundAndCostsSpeed(GameTestHelper t) {
        var l=t.getLevel();
        try (var a=new Arena(t,166)) {
            var p=a.p;
            a.vulnerable();
            var foe=a.mob(EntityType.VINDICATOR,2);
            var other=a.mob(EntityType.VINDICATOR,5);
            a.arm(DAINSLEIF);
            t.assertTrue(p.hurt(l.damageSources().mobAttack(foe),2),"a real wound was required");
            p.attack(other);
            t.assertTrue(!other.hasEffect(MobEffects.WEAKNESS) && !p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"unrelated counter");
            a.arm(DAINSLEIF);
            p.attack(foe);
            t.assertTrue(foe.hasEffect(MobEffects.WEAKNESS) && foe.getEffect(MobEffects.WEAKNESS).getDuration()==30
                    && p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                    && p.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration()==10,"missing revenge cost");
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void durandalBracesOneMeleeHitWithoutReducingDamage(GameTestHelper t) {
        var l=t.getLevel();
        try (var a=new Arena(t,173)) {
            var p=a.p;
            a.vulnerable();
            var foe=a.mob(EntityType.VINDICATOR,2);
            a.arm(DURANDAL);
            p.attack(foe);
            t.assertTrue(VaultTraits.knockback(p,l.damageSources().magic(),.4)==.4,"absorbed non-melee impulse");
            for (int i=0;i<2;i++) {
                p.setDeltaMovement(Vec3.ZERO);
                p.invulnerableTime=0;
                float hp=p.getHealth();
                p.hurt(l.damageSources().mobAttack(foe),4);
                double impulse=p.getDeltaMovement().horizontalDistance();
                t.assertTrue(hp-p.getHealth()==4 && Math.abs(impulse-(i==0?.2:.4))<.001,
                        "brace "+i+" impulse "+impulse+" damage "+(hp-p.getHealth()));
            }
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void harpeStopsOnlyOneInstantHeal(GameTestHelper t) {
        try (var a=new Arena(t,183)) {
            var witch=a.mob(EntityType.WITCH,2);
            witch.setHealth(300);
            a.arm(HARPE);
            a.p.attack(witch);
            float after=witch.getHealth();
            witch.heal(2);
            for (int i=0;i<2;i++) {
                witch.addEffect(new MobEffectInstance(MobEffects.HEAL,1));
                witch.tick();
                t.assertTrue(witch.getHealth()==after+2+4*i,"drink "+i+" health "+witch.getHealth()+" from "+after);
            }
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void vajraBreaksDrawOnlyInHand(GameTestHelper t) {
        for (boolean real:List.of(false,true)) try (var a=new Arena(t,190)) {
            var foe=a.mob(EntityType.SKELETON,2);
            foe.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
            foe.startUsingItem(InteractionHand.MAIN_HAND);
            t.assertTrue(foe.isUsingItem(),"skeleton failed to draw");
            if (real) {
                a.arm(VAJRA);
                a.p.attack(foe);
            } else {
                var ghost=VaultTraits.projection(a.p,VAJRA.id());
                t.assertTrue(ghost.hit(a.p,foe,1) && ghost.spent(),"projection did not spark");
            }
            t.assertTrue(foe.isUsingItem()!=real && foe.getDeltaMovement().z>=(real?.39:.19),
                    "incorrect bow interrupt or push "+real+" "+foe.getDeltaMovement());
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void caladbolgOnlyDropsAirbornePhantomsOrVexes(GameTestHelper t) {
        try (var a=new Arena(t,199)) {
            var grounded=a.mob(EntityType.VEX,2);
            grounded.setOnGround(true);
            var ordinary=a.mob(EntityType.VINDICATOR,4);
            var flying=a.mob(EntityType.PHANTOM,6);
            flying.setOnGround(false);
            for (var foe:List.of(grounded,ordinary,flying)) {
                a.arm(CALADBOLG);
                a.p.attack(foe);
                t.assertTrue((foe.getDeltaMovement().y<-.35)==(foe==flying),
                        "downward strike "+foe.getType()+" "+foe.getDeltaMovement());
            }
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void projectionsSpendFirstFullContactAndShareCooldown(GameTestHelper t) {
        try (var a=new Arena(t,215); var b=new Arena(t,221)) {
            var front=a.mob(EntityType.VINDICATOR,2);
            var rear=a.mob(EntityType.VINDICATOR,2.88);
            var fresh=a.mob(EntityType.VINDICATOR,6);
            var sword=VaultTraits.projection(a.p,SKYNEEDLE.id());
            t.assertTrue(VaultTraits.projection(a.p,CleaveTime.id("vault_missing"))==null
                    && !sword.hit(a.p,front,.6F) && !sword.hit(b.p,front,1) && !sword.spent(),"unverified projection");
            t.assertTrue(sword.hit(a.p,front,1) && sword.spent() && !sword.hit(a.p,fresh,1)
                    && rear.getDeltaMovement().z>.19 && rear.getHealth()==500,"pierce did not move exactly one body");
            var other=VaultTraits.projection(b.p,FROSTSPIRE.id());
            t.assertTrue(!other.hit(b.p,rear,1) && other.spent(),"two casters stacked on the same target");
            var frost=VaultTraits.projection(b.p,FROSTSPIRE.id());
            t.assertTrue(frost.hit(b.p,fresh,1) && fresh.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration()==15
                    && VaultDraw.owned(a.p).isEmpty() && VaultDraw.owned(b.p).isEmpty(),"projection gear leak or duration");
            var expired=VaultTraits.projection(a.p,HARPE.id());
            expired.close();
            t.assertTrue(!expired.hit(a.p,front,1),"closed projection");
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void fullStrikeOnlyAndNoRearThroughGlass(GameTestHelper t) {
        var l=t.getLevel();
        try (var a=new Arena(t,231)) {
            var front=a.mob(EntityType.VINDICATOR,1.5);
            var rear=a.mob(EntityType.VINDICATOR,3.25);
            var pane=BlockPos.containing(front.getBoundingBox().getCenter().add(0,0,1));
            l.setBlockAndUpdate(pane,Blocks.GLASS.defaultBlockState());
            try {
                a.arm(SKYNEEDLE);
                a.p.attack(front);
                t.assertTrue(rear.getDeltaMovement().lengthSqr()==0,"pierce crossed a wall");
                a.arm(FROSTSPIRE);
                front.invulnerableTime=0;
                a.p.resetAttackStrengthTicker();
                a.p.attack(front);
                t.assertTrue(!front.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"weak swing applied frost");
                a.arm(FROSTSPIRE);
                front.invulnerableTime=0;
                a.p.attack(front);
                t.assertTrue(front.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && front.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration()==30,"full melee frost");
            } finally { l.removeBlock(pane,false); }
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void aParkedVolleyCannotBorrowLootingFromTheNextWeapon(GameTestHelper t) {
        var l=t.getLevel();
        try (var a=new Arena(t,249)) {
            var p=a.p;
            var enemy=a.mob(EntityType.VINDICATOR,8);
            a.offer(HARPE);
            SpellNet.handle(p,Action.VAULT_PARK);
            a.arm(SKYNEEDLE);
            p.getMainHandItem().enchant(l.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolderOrThrow(Enchantments.LOOTING),3);
            var increase=EnchantedCountIncreaseFunction.lootingMultiplier(l.registryAccess(),ConstantValue.exactly(1)).build();
            var chance=LootItemRandomChanceWithEnchantedBonusCondition.randomChanceAndLootingBoost(l.registryAccess(),0,1).build();
            for (boolean gate:List.of(true,false)) {
                var source=gate ? new VaultCast.ProjectedHit(p) : l.damageSources().playerAttack(p);
                var params=new LootParams.Builder(l).withParameter(LootContextParams.THIS_ENTITY,enemy)
                        .withParameter(LootContextParams.ORIGIN,enemy.position())
                        .withParameter(LootContextParams.DAMAGE_SOURCE,source)
                        .withParameter(LootContextParams.ATTACKING_ENTITY,p)
                        .withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY,p)
                        .withParameter(LootContextParams.LAST_DAMAGE_PLAYER,p).create(LootContextParamSets.ENTITY);
                var context=new LootContext.Builder(params).create(java.util.Optional.empty());
                var result=increase.apply(new ItemStack(Items.STONE),context);
                t.assertTrue(source.getEntity()==p && (source.getWeaponItem()==null)==gate
                        && result.getCount()==(gate?1:4) && chance.test(context)!=gate,
                        "projected/physical loot mixup "+gate+" "+result.getCount());
            }
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void obstructedTapKeepsOrdinaryFallbackAndCostsNothing(GameTestHelper t) {
        var l=t.getLevel();
        var a=new Arena(t,58);
        var target=a.mob(EntityType.VINDICATOR,12);
        var blade=a.offer(FROSTSPIRE);
        var f=VaultPattern.Frame.of(a.p,1);
        var wall=BlockPos.containing(f.gate(0));
        l.setBlockAndUpdate(wall,Blocks.GLASS.defaultBlockState());
        a.tap();
        l.removeBlock(wall,false);
        t.runAfterDelay(14,()->{
            try {
                t.assertTrue(blade.getDamageValue()==0 && target.getHealth()==490 && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "clipped tap lost its ordinary shot or spent a blocked leader");
                t.succeed();
            } finally { a.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_treasures")
    public static void flankCancelAndRecallNeverSpendTwice(GameTestHelper t) {
        var a=new Arena(t,270);
        var enemy=a.mob(EntityType.VINDICATOR,12);
        var blade=a.offer(FROSTSPIRE);
        SpellNet.handle(a.p,Action.VAULT_PRESS);
        t.runAfterDelay(24,()->{
            try {
                t.assertTrue(enemy.getHealth()<500 && !enemy.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && blade.getDamageValue()==0,"flanks spent the offer");
                SpellNet.handle(a.p,Action.CANCEL);
                SpellNet.handle(a.p,Action.VAULT_PARK);
                SpellNet.handle(a.p,Action.VAULT_FIRE);
                SpellNet.handle(a.p,Action.VAULT_RECALL);
                SpellNet.handle(a.p,Action.VAULT_FIRE);
                t.assertTrue(blade.getDamageValue()==1,"placement, queue or recall changed wear");
                t.succeed();
            } finally { a.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_treasury_heads")
    public static void eachNewOffhandUsesItsShortVariant(GameTestHelper t) {
        var l=t.getLevel();
        var cases=new ArrayList<Arena>();
        // NoAI mobs retain the hit velocity but do not travel on 1.21.1. Compare the
        // actual impulse to an otherwise identical, unselected tap at the same tick.
        var bowControl=new Arena(t,161);
        var bow=bowControl.mob(EntityType.SKELETON,10);
        bow.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
        bow.startUsingItem(InteractionHand.MAIN_HAND);
        bowControl.tap();
        var airControl=new Arena(t,211);
        var air=airControl.mob(EntityType.VEX,10);
        air.setPos(airControl.p.getEyePosition().add(0,-.35,10));
        airControl.tap();
        var blades=List.of(MERODACH,DAINSLEIF,DURANDAL,HARPE,VAJRA,CALADBOLG);
        for (var blade:blades) {
            var a=new Arena(t,45+cases.size()*20);
            cases.add(a);
            if (blade==DURANDAL || blade==DAINSLEIF) a.vulnerable();
            var foe=a.mob(switch (blade) {
                case HARPE -> EntityType.WITCH;
                case VAJRA -> EntityType.SKELETON;
                case CALADBOLG -> EntityType.VEX;
                default -> EntityType.VINDICATOR;
            },10);
            switch (blade) {
                case MERODACH -> foe.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
                case DAINSLEIF -> a.p.hurt(l.damageSources().mobAttack(foe),2);
                case VAJRA -> {
                    foe.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
                    foe.startUsingItem(InteractionHand.MAIN_HAND);
                }
                case CALADBOLG -> foe.setPos(a.p.getEyePosition().add(0,-.35,10));
                default -> {}
            }
            a.offer(blade);
            a.tap();
        }
        t.runAfterDelay(10,()->{
            for (int i=0;i<cases.size();i++) {
                var a=cases.get(i);
                var foe=a.targets.getFirst();
                var p=a.p;
                var blade=blades.get(i);
                t.assertTrue(foe.getHealth()<500 && p.getOffhandItem().getDamageValue()==1,"no gate contact "+blade);
                switch (blade) {
                    case MERODACH -> {
                        var victim=a.mob(EntityType.VINDICATOR,15);
                        victim.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);
                        victim.hurt(l.damageSources().mobAttack(foe),8);
                        t.assertTrue(victim.getHealth()==496,"gate sword suppression");
                    }
                    case DAINSLEIF -> t.assertTrue(foe.hasEffect(MobEffects.WEAKNESS)
                            && foe.getEffect(MobEffects.WEAKNESS).getDuration()<=15,"gate revenge");
                    case DURANDAL -> {
                        p.setDeltaMovement(Vec3.ZERO);
                        p.hurt(l.damageSources().mobAttack(foe),4);
                        t.assertTrue(Math.abs(p.getDeltaMovement().horizontalDistance()-.2)<.001,"gate brace");
                    }
                    case HARPE -> {
                        float hp=foe.getHealth();
                        foe.addEffect(new MobEffectInstance(MobEffects.HEAL,1));
                        foe.tick();
                        t.assertTrue(foe.getHealth()==hp,"gate failed to sever");
                    }
                    case VAJRA -> {
                        double extra=foe.getZ()-p.getZ()-bow.getZ()+bowControl.p.getZ()
                                +foe.getDeltaMovement().z-bow.getDeltaMovement().z;
                        t.assertTrue(foe.isUsingItem() && bow.isUsingItem() && foe.getHealth()==bow.getHealth()
                                && extra>.10,"gate draw "+foe.isUsingItem()+" vs "+bow.isUsingItem()+" extra push "+extra);
                    }
                    case CALADBOLG -> {
                        double down=air.getY()-airControl.p.getY()-foe.getY()+p.getY()
                                +air.getDeltaMovement().y-foe.getDeltaMovement().y;
                        t.assertTrue(foe.getHealth()==air.getHealth() && down>.10,"gate extra descent "+down);
                    }
                    default -> throw new AssertionError(blade);
                }
            }
        });
        t.runAfterDelay(27,()->{
            try {
                t.assertTrue(!cases.get(1).targets.getFirst().hasEffect(MobEffects.WEAKNESS),"short rider lasted a full melee window");
                t.succeed();
            } finally { cases.forEach(Arena::close); bowControl.close(); airControl.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_treasury_heads",timeoutTicks=95)
    public static void petalShieldStopsTheSelectedLeader(GameTestHelper t) {
        var a=new Arena(t,184);
        var guard=MindMenuTests.equip(t);
        var pos=a.p.position().add(0,0,14);
        guard.moveTo(pos.x,pos.y,pos.z,180,0);
        guard.setNoGravity(true);
        SpellNet.handle(guard,Action.SELECT_RHO_AIAS);
        SpellNet.handle(guard,Action.WARD_PRESS);
        var foe=a.mob(EntityType.VINDICATOR,13);
        var sword=a.offer(FROSTSPIRE);
        t.runAfterDelay(WardGeometry.FULLY_OPEN+1,a::tap);
        t.runAfterDelay(WardGeometry.FULLY_OPEN+14,()->{
            try {
                t.assertTrue(SpellNet.ward(guard).hitLayer()>=0 && sword.getDamageValue()==1
                        && foe.getHealth()==500 && !foe.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"rider crossed shield");
                t.succeed();
            } finally { SpellNet.leave(guard); guard.discard(); a.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_treasury_sky",timeoutTicks=116)
    public static void parkedThousandCommitsOnceAndNeverPromotesBlockedHead(GameTestHelper t) {
        var l=t.getLevel();
        var a=new Arena(t,105);
        var b=new Arena(t,198);
        var downstream=a.mob(EntityType.VINDICATOR,12);
        var frame=VaultPattern.Frame.of(a.p,1);
        var leader=frame.skyShot(78,VaultCast.aim(a.p,frame));
        var blocked=b.mob(EntityType.VINDICATOR,12);
        var blade=a.offer(FROSTSPIRE);
        var other=b.offer(FROSTSPIRE);
        var f=VaultPattern.Frame.of(b.p,1);
        var aim=VaultCast.aim(b.p,f);
        var wall=BlockPos.containing(f.origin(78,aim));
        l.setBlockAndUpdate(wall,Blocks.GLASS.defaultBlockState());
        t.assertTrue(VaultCast.origin(b.p,f,aim,78)==null && VaultCast.origin(b.p,f,aim,79)!=null,"bad obstruction fixture");
        for (var arena:List.of(a,b)) {
            SpellNet.handle(arena.p,Action.SELECT_VAULT_SKY);
            SpellNet.handle(arena.p,Action.VAULT_PARK);
            arena.p.getInventory().setItem(14,arena.p.getOffhandItem());
            arena.p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            arena.offer(ECLIPSE);
            arena.p.setPos(arena.p.position().add(33,0,0));
        }
        // Slot 78 has no damage priority. Put a witness inside its first step so a faster
        // arc hitting the aim point cannot start vanilla invulnerability before it.
        var live=a.mob(EntityType.VINDICATOR,1);
        live.setPos(leader.point(.55).add(0,-1,0));
        t.assertTrue(blade.getDamageValue()==1 && other.getDamageValue()==0,"standing head wear");
        t.runAfterDelay(55,()->{
            t.assertTrue(live.getHealth()<500 && live.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                    && !live.hasEffect(MobEffects.GLOWING),"station head "+live.getHealth()+" "+live.getActiveEffects());
            t.assertTrue(downstream.getHealth()<500 && !downstream.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "another slot inherited the lead");
            t.assertTrue(blocked.getHealth()<500 && !blocked.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                    && !blocked.hasEffect(MobEffects.GLOWING),"blocked 78 promoted a different gate");
        });
        t.runAfterDelay(95,()->{
            try {
                t.assertTrue(blade.getDamageValue()==1 && other.getDamageValue()==0
                        && a.p.getOffhandItem().getDamageValue()==0 && !live.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && !live.hasEffect(MobEffects.GLOWING),"later wave spent a second use");
                t.assertTrue(l.getEntitiesOfClass(ItemEntity.class,live.getBoundingBox().inflate(12),
                        e->VaultTreasure.of(e.getItem())!=null).isEmpty(),"canopy dropped treasures");
                t.succeed();
            } finally { l.removeBlock(wall,false); a.close(); b.close(); }
        });
    }
}
