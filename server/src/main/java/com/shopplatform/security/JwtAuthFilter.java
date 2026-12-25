package com.shopplatform.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shopplatform.auth.Account;
import com.shopplatform.auth.AccountMapper;
import com.shopplatform.merchant.Merchant;
import com.shopplatform.merchant.MerchantMapper;
import com.shopplatform.merchant.MerchantStaff;
import com.shopplatform.merchant.MerchantStaffMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final AccountMapper accountMapper;
    private final MerchantStaffMapper staffMapper;
    private final MerchantMapper merchantMapper;

    public JwtAuthFilter(JwtService jwtService, AccountMapper accountMapper,
                         MerchantStaffMapper staffMapper, MerchantMapper merchantMapper) {
        this.jwtService = jwtService;
        this.accountMapper = accountMapper;
        this.staffMapper = staffMapper;
        this.merchantMapper = merchantMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            try {
                Claims claims = jwtService.parse(token);
                if ("access".equals(jwtService.tokenType(claims))) {
                    Long accountId = jwtService.accountId(claims);
                    Account account = accountMapper.selectById(accountId);
                    if (account != null && "ACTIVE".equals(account.getStatus())) {
                        AuthPrincipal principal = buildPrincipal(account);
                        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                                principal, null, List.of(new SimpleGrantedAuthority("ROLE_AUTHENTICATED")));
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    }
                }
            } catch (JwtException | IllegalArgumentException ignored) {
                // 无效 token：保持匿名，由入口点返回 401
            }
        }
        chain.doFilter(request, response);
    }

    private AuthPrincipal buildPrincipal(Account account) {
        MerchantStaff staff = staffMapper.selectOne(new LambdaQueryWrapper<MerchantStaff>()
                .eq(MerchantStaff::getAccountId, account.getId()));
        Long merchantId = null;
        String merchantName = null;
        String merchantStatus = null;
        String openStatus = null;
        String dept = null;
        String staffRole = null;
        String staffStatus = null;
        if (staff != null) {
            Merchant merchant = merchantMapper.selectById(staff.getMerchantId());
            merchantId = staff.getMerchantId();
            dept = staff.getDept();
            staffRole = staff.getStaffRole();
            staffStatus = staff.getStatus();
            if (merchant != null) {
                merchantName = merchant.getShopName();
                merchantStatus = merchant.getStatus();
                openStatus = merchant.getOpenStatus();
            }
        }
        return new AuthPrincipal(
                account.getId(), account.getLoginName(), account.getNickname(), account.getAdminLevel(),
                merchantId, merchantName, merchantStatus, openStatus, dept, staffRole, staffStatus);
    }
}
