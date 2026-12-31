import { Slot } from '@radix-ui/react-slot';
import { cva, type VariantProps } from 'class-variance-authority';
import { forwardRef, type ButtonHTMLAttributes } from 'react';
import { cn } from '@/lib/utils';
import { Spinner } from './spinner';

const buttonVariants = cva(
  'inline-flex items-center justify-center gap-2 rounded-md font-medium whitespace-nowrap transition-colors duration-150 ease-calm disabled:pointer-events-none disabled:opacity-60 cursor-pointer',
  {
    variants: {
      variant: {
        primary: 'bg-primary text-primary-foreground hover:bg-primary/90',
        secondary: 'bg-text-primary/5 text-text-primary hover:bg-text-primary/10',
        outline:
          'border border-text-primary/15 bg-surface text-text-primary hover:bg-text-primary/5',
        ghost: 'text-text-secondary hover:bg-text-primary/5 hover:text-text-primary',
        danger: 'bg-danger-strong text-white hover:bg-danger-strong/90',
        link: 'text-primary underline underline-offset-4 hover:decoration-2',
      },
      size: {
        // Compact for a mouse; full-size touch targets on phones and tablets.
        sm: 'h-8 px-2.5 text-sm pointer-coarse:h-9 pointer-coarse:px-3',
        md: 'h-9 px-3.5 text-sm pointer-coarse:h-11 pointer-coarse:px-5',
        lg: 'h-11 px-5 text-base pointer-coarse:h-12',
        icon: 'h-8 w-8 pointer-coarse:h-11 pointer-coarse:w-11',
      },
    },
    compoundVariants: [
      {
        variant: 'link',
        class:
          'h-auto min-h-6 px-0 pointer-coarse:h-auto pointer-coarse:min-h-9 pointer-coarse:px-0',
      },
    ],
    defaultVariants: { variant: 'primary', size: 'md' },
  },
);

export interface ButtonProps
  extends ButtonHTMLAttributes<HTMLButtonElement>, VariantProps<typeof buttonVariants> {
  asChild?: boolean;
  loading?: boolean;
}

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(
  (
    { className, variant, size, asChild = false, loading = false, disabled, children, ...props },
    ref,
  ) => {
    if (asChild) {
      return (
        <Slot ref={ref} className={cn(buttonVariants({ variant, size }), className)} {...props}>
          {children}
        </Slot>
      );
    }
    return (
      <button
        ref={ref}
        className={cn(buttonVariants({ variant, size }), className)}
        disabled={disabled || loading}
        aria-busy={loading || undefined}
        {...props}
      >
        {loading && <Spinner className="h-4 w-4" label="" />}
        {children}
      </button>
    );
  },
);
Button.displayName = 'Button';

export { buttonVariants };
