package embedded.bedrock;

/** Navro Collider's ordinary Bedrock player step; mounted/WASD-controlled actors remain unsupported. */
public final class StepHeight {
    public static final float BEDROCK_WALKING = 0.5625F;
    private StepHeight() {}
    public static float resolve(boolean bedrockSession, float javaHeight) {
        return bedrockSession ? BEDROCK_WALKING : Math.clamp(javaHeight, 0F, 4F);
    }
}
