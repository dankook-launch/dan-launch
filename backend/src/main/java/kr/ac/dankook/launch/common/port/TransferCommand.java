package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public record TransferCommand(
    TransferType type, Long fromWalletId, long toWalletId, long amount, TransferCause cause) {}
