/**
 * @module ViewsAuthPageShell
 * @description Общая оболочка auth-страниц с единым контейнером и заголовком формы.
 */

import type { FormEventHandler, ReactNode } from 'react';

import './auth.scss';

/** Пропсы общей оболочки auth-страницы. */
interface AuthPageShellProps {
    /** Заголовок формы. */
    title: string;
    /** Обработчик отправки формы. Если не передан, оболочка рендерит обычный контейнер без form. */
    onSubmit?: FormEventHandler<HTMLFormElement>;
    /** Внутреннее содержимое формы. */
    children: ReactNode;
}

/**
 * Отрисовывает общий каркас auth-формы без привязки к конкретной странице.
 * @param props - Заголовок, submit-обработчик и содержимое формы
 * @returns JSX-элемент auth-оболочки
 */
export const AuthPageShell = ({ title, onSubmit, children }: AuthPageShellProps) => {
    return (
        <div className="auth-container">
            <h2>{title}</h2>
            {onSubmit ? (
                <form onSubmit={onSubmit}>
                    {children}
                </form>
            ) : (
                <div>
                    {children}
                </div>
            )}
        </div>
    );
};
