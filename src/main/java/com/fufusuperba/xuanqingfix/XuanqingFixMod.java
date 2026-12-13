package com.fufusuperba.xuanqingfix;

import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod("xuanqingfix")
public class XuanqingFixMod {
    public static final String MODID = "xuanqingfix";
    private static final Logger LOGGER = LogManager.getLogger();

    public XuanqingFixMod() {
        LOGGER.info("[XuanqingFix] Server fix mod loaded. Will intercept client-only block registrations on dedicated server.");
    }
}
