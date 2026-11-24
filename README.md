# Math
This branch dedicated mathematics our fan

# Circuit of regulator 

<img width="480" height="375" alt="Schematic regulator" src="https://github.com/user-attachments/assets/98b0acff-da25-4d45-800d-649ae908add1" />

The feedback signal enters the regulator, passes through three parts and goes to the output.

# Gain factor
<img width="480" height="375" alt="PID_Compensation_Animated" src="https://github.com/user-attachments/assets/ef0ccd49-3612-48b6-9023-43eb59bd03a5" />

Visual representation of proportional, integral and differential gain factor.

# Code to realization gain factor

<img width="800" height="206" alt="Code gain factor" src="https://github.com/user-attachments/assets/1bdd57b6-2fc4-4d09-abdd-74ec22da7466" />

1) The proportional part (err) shows the current difference between the engine speed and the set speed.
2) The differential part (D) looks at the difference between the current discrepancy and the discrepancy for the previous period, divided by the period itself - how much the error increases or decreases over time.
3) The integral part shows the total difference between all achieved levels and the set one.
* We want all the parts to be equal to 0

# Settings PID

<img width="500" height="206" alt="Code PID" src="https://github.com/user-attachments/assets/cb6918ea-e7a1-4f0f-b0aa-1c86073d6b5f" />
