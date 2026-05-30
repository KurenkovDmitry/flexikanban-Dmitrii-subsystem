package com.flexikanban.userservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Конфигурационный класс для предоставления системного времени в приложении.
 *
 * <p>Назначение:
 * централизованно определить источник текущего времени (Clock),
 * который будет использоваться во всех компонентах приложения.</p>
 *
 * <p>Почему это важно:
 * <ul>
 *   <li>облегчает тестирование (можно подменить Clock на фиксированное время)</li>
 *   <li>избавляет от прямого вызова System.currentTimeMillis() / Instant.now()</li>
 *   <li>обеспечивает единообразие работы со временем во всем сервисе</li>
 * </ul>
 * </p>
 *
 * <p>Пример использования:
 * вместо Instant.now() -> внедряется Clock и используется Instant.now(clock)</p>
 */
@Configuration
public class ClockConfig {

    /**
     * Создает бин системных часов, который будет использоваться в приложении.
     *
     * <p>Возвращаемый объект:
     * {@link Clock#systemUTC()} — системные часы в UTC (универсальное время).</p>
     *
     * <p>Почему именно UTC:
     * <ul>
     *   <li>исключает проблемы с часовыми поясами</li>
     *   <li>упрощает хранение времени в базе данных</li>
     *   <li>стандартная практика для backend-сервисов</li>
     * </ul>
     * </p>
     *
     * <p>Как используется:
     * Spring зарегистрирует этот метод как бин, и его можно внедрять:
     * <pre>
     *   @Autowired
     *   private Clock clock;
     * </pre>
     * </p>
     *
     * @return экземпляр {@link Clock}, настроенный на системное UTC-время
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
