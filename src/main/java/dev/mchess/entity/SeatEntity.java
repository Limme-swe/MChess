package dev.mchess.entity;

import dev.mchess.block.ChessChairBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * What a player sits on when they sit on a chess chair: something that cannot be seen or touched, and that
 * the player rides the way they would ride a boat that never moves.
 *
 * It exists only while somebody sits on it. It looks the way the chair does, and keeps the sitter's body
 * turned that way; their head is free to look around.
 */
public class SeatEntity extends Entity {
	/** How far the sitter can turn their head to either side, in degrees. */
	private static final float HEAD_TURN = 120.0F;
	/** An empty seat goes away after this many ticks. */
	private static final int EMPTY_TICKS = 10;

	private int empty;

	public SeatEntity(EntityType<?> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	@Override
	public void tick() {
		if (level().isClientSide()) {
			return;
		}
		// Nobody on it (they got up), or no chair under it (it was broken or pushed away): the seat is gone.
		empty = getPassengers().isEmpty() ? empty + 1 : 0;
		if (empty > EMPTY_TICKS || !(level().getBlockState(blockPosition()).getBlock() instanceof ChessChairBlock)) {
			discard();
		}
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction move) {
		super.positionRider(passenger, move);
		faceForward(passenger);
	}

	@Override
	public void onPassengerTurned(Entity passenger) {
		faceForward(passenger);
	}

	/** Keeps the sitter's body square on the chair, and stops their head where a neck would. */
	private void faceForward(Entity passenger) {
		passenger.setYBodyRot(getYRot());
		float turned = Mth.wrapDegrees(passenger.getYRot() - getYRot());
		float allowed = Mth.clamp(turned, -HEAD_TURN, HEAD_TURN);
		passenger.yRotO += allowed - turned;
		passenger.setYRot(passenger.getYRot() + allowed - turned);
		passenger.setYHeadRot(passenger.getYRot());
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		// Getting up: step back from the table if there is room, otherwise to one side. Never onto the table.
		BlockPos chair = blockPosition();
		Direction facing = getDirection();
		for (Direction way : new Direction[] {facing.getOpposite(), facing.getClockWise(), facing.getCounterClockWise()}) {
			Vec3 spot = DismountHelper.findSafeDismountLocation(passenger.getType(), level(), chair.relative(way), false);
			if (spot != null) {
				return spot;
			}
		}
		return new Vec3(getX(), chair.getY() + 1.0, getZ());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public PushReaction getPistonPushReaction() {
		return PushReaction.IGNORE;
	}

	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	@Override
	public boolean canUsePortal(boolean allowPassengers) {
		return false;
	}
}
